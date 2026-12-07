package com.jobsearch.service.source.linkedin

import com.jobsearch.repository.JobSourceRepository
import com.jobsearch.repository.entity.SearchQuery
import com.jobsearch.repository.entity.SourceStatus
import com.jobsearch.repository.entity.SourceType
import com.jobsearch.service.polling.SourceStatusService
import com.jobsearch.service.source.FetchedJob
import com.jobsearch.service.source.JobSourceAdapter
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

/** The LinkedIn source was paused (signed out or checkpoint); the poll reports this as a failed query. */
class LinkedInSourcePausedException(message: String) : IllegalStateException(message)

/**
 * The LinkedIn source (ADR 001, docs/design/linkedin-scraper.md): opens each search URL from the config
 * (`search_query.search_url`, synced from linkedin.yml) in the already signed-in browser profile and reads the job
 * cards. Conservative by design:
 * - never loads the same search more often than every [MIN_INTERVAL], even for a manual "Poll now";
 * - waits `pause-between-searches` between two page loads; searches run one at a time (the poller is serial);
 * - when the session is signed out or LinkedIn shows a security checkpoint it **pauses the source** and stops;
 *   it never signs in and never tries to get around a checkpoint;
 * - when a search keeps returning a page without recognisable job cards ([UNKNOWN_THRESHOLD] polls in a row),
 *   it logs an error once and shows a warning on the source, so a broken parser isn't silent.
 */
@Component
class LinkedInJobSourceAdapter(
    private val loader: LinkedInPageLoader,
    private val properties: LinkedInProperties,
    private val statuses: SourceStatusService,
    private val sources: JobSourceRepository,
    private val sleeper: Sleeper,
    private val clock: Clock,
) : JobSourceAdapter {

    override val type = SourceType.LINKEDIN
    private val log = LoggerFactory.getLogger(javaClass)

    /** Last page load of any search, for `pause-between-searches`. */
    @Volatile
    private var lastLoadAt: Instant? = null

    /**
     * When each search (by query id) was last actually loaded. Not `query.lastPolledAt`: the poller also updates
     * that when this adapter skips a search, which would push the next real load further out.
     */
    private val lastLoadBySearch = ConcurrentHashMap<Long, Instant>()

    /** Consecutive UNKNOWN pages per search (by query id). */
    private val unknownStreak = ConcurrentHashMap<Long, Int>()

    override fun fetch(query: SearchQuery, since: Instant?): List<FetchedJob> {
        val queryId = requireNotNull(query.id)
        val sourceId = requireNotNull(query.source.id)
        // Re-read the status: an earlier search in this poll may have paused the source.
        val status = sources.findById(sourceId).map { it.status }.orElse(null)
        if (status != SourceStatus.ACTIVE) {
            log.info("LinkedIn source {} is {}; skipping search '{}'", sourceId, status, query.keywords)
            return emptyList()
        }
        val last = lastLoadBySearch[queryId] ?: query.lastPolledAt
        if (last != null && Duration.between(last, clock.instant()) < MIN_INTERVAL) {
            log.info("LinkedIn search '{}' was loaded at {}; waiting at least {} between loads", query.keywords, last, MIN_INTERVAL)
            return emptyList()
        }
        val url = query.searchUrl
            ?: throw IllegalStateException("LinkedIn search '${query.keywords}' has no search URL; set it in linkedin.yml")

        val page = loadWithRetry(queryId, url)
        val result = LinkedInResultsParser.parse(page.html, page.url, clock.instant())
        when (result.kind) {
            LinkedInPageKind.LOGIN_WALL -> pause(sourceId, SourceStatus.NEEDS_LOGIN, SIGNED_OUT_REASON)
            LinkedInPageKind.CHECKPOINT -> pause(sourceId, SourceStatus.PAUSED_CHECKPOINT, CHECKPOINT_REASON)
            LinkedInPageKind.UNKNOWN -> recordUnknown(queryId, sourceId, query.keywords, page.url)
            LinkedInPageKind.NO_RESULTS -> {
                log.info("LinkedIn search '{}' has no results", query.keywords)
                recordRecognised(queryId, sourceId)
            }
            LinkedInPageKind.RESULTS -> {
                if (result.skippedCards > 0) {
                    log.warn("LinkedIn search '{}': skipped {} job cards without a readable title", query.keywords, result.skippedCards)
                }
                recordRecognised(queryId, sourceId)
            }
        }
        return result.jobs
    }

    private fun loadWithRetry(queryId: Long, url: String): LoadedPage {
        waitBetweenLoads()
        return try {
            loader.load(url)
        } catch (e: Exception) {
            log.warn("Loading a LinkedIn search failed ({}); retrying once in {}", e.toString(), RETRY_BACKOFF)
            sleeper.sleep(RETRY_BACKOFF)
            loader.load(url)
        } finally {
            // Counts as a load even when it failed: LinkedIn was contacted.
            val now = clock.instant()
            lastLoadAt = now
            lastLoadBySearch[queryId] = now
        }
    }

    private fun waitBetweenLoads() {
        val previous = lastLoadAt ?: return
        val wait = Duration.between(clock.instant(), previous.plus(properties.pauseBetweenSearches))
        if (!wait.isNegative && !wait.isZero) sleeper.sleep(wait)
    }

    private fun recordUnknown(queryId: Long, sourceId: Long, name: String, pageUrl: String) {
        val streak = unknownStreak.merge(queryId, 1, Int::plus)!!
        log.warn(
            "LinkedIn search '{}' loaded {} but no job cards were found ({} in a row); LinkedIn may have changed its " +
                "page (update LinkedInResultsParser.Selectors)", name, pageUrl, streak,
        )
        if (streak == UNKNOWN_THRESHOLD) {
            log.error(
                "LinkedIn search '{}' found no recognisable job cards {} polls in a row. The page layout has probably " +
                    "changed: update LinkedInResultsParser.Selectors and add a fixture of the new page.", name, streak,
            )
            statuses.warn(sourceId, UNKNOWN_WARNING)
        }
    }

    /** The page was recognised: ends this search's UNKNOWN streak, and clears the warning once no search has one. */
    private fun recordRecognised(queryId: Long, sourceId: Long) {
        val hadStreak = unknownStreak.remove(queryId) ?: 0
        if (hadStreak >= UNKNOWN_THRESHOLD && unknownStreak.values.none { it >= UNKNOWN_THRESHOLD }) {
            statuses.clearWarning(sourceId)
        }
    }

    private fun pause(sourceId: Long, status: SourceStatus, reason: String): Nothing {
        statuses.pause(sourceId, status, reason)
        throw LinkedInSourcePausedException(reason)
    }

    companion object {
        val MIN_INTERVAL: Duration = LinkedInProperties.MIN_POLL_INTERVAL
        val RETRY_BACKOFF: Duration = Duration.ofSeconds(5)
        const val UNKNOWN_THRESHOLD = 3

        const val SIGNED_OUT_REASON = "The LinkedIn session in the browser profile is no longer signed in. The app " +
            "doesn't sign in: sign in again in that profile outside the app, then resume the source."
        const val CHECKPOINT_REASON = "LinkedIn showed a security check (CAPTCHA). Complete it in the browser profile " +
            "outside the app, wait a while, then resume the source."
        const val UNKNOWN_WARNING = "Searches keep finding no recognisable job cards; LinkedIn has probably changed " +
            "its page layout. Polling continues."
    }
}
