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

/** The LinkedIn source was paused (login wall or checkpoint); the poll reports this as a failed query. */
class LinkedInSourcePausedException(message: String) : IllegalStateException(message)

/**
 * The LinkedIn source (ADR 001): opens each configured search URL in the signed-in browser profile and reads the
 * job cards. Conservative by design:
 * - never polls the same search more often than every [MIN_INTERVAL], even for a manual "Poll now";
 * - waits `pause-between-searches` between two page loads; searches run one at a time (the poller is serial);
 * - on a login wall or security checkpoint it **pauses the source** and stops; it never tries to get around them.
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

    @Volatile
    private var lastLoadAt: Instant? = null

    override fun fetch(query: SearchQuery, since: Instant?): List<FetchedJob> {
        val sourceId = requireNotNull(query.source.id)
        // Re-read the status: an earlier search in this poll may have paused the source.
        val status = sources.findById(sourceId).map { it.status }.orElse(null)
        if (status != SourceStatus.ACTIVE) {
            log.info("LinkedIn source {} is {}; skipping search '{}'", sourceId, status, query.keywords)
            return emptyList()
        }
        val last = query.lastPolledAt
        if (last != null && Duration.between(last, clock.instant()) < MIN_INTERVAL) {
            log.info("LinkedIn search '{}' was polled at {}; waiting at least {} between polls", query.keywords, last, MIN_INTERVAL)
            return emptyList()
        }
        val url = query.searchUrl
            ?: throw IllegalStateException("LinkedIn search '${query.keywords}' has no search URL; set it in linkedin.yml")

        val page = loadWithRetry(url)
        val result = LinkedInResultsParser.parse(page.html, page.url, clock.instant())
        when (result.kind) {
            LinkedInPageKind.LOGIN_WALL -> pause(sourceId, SourceStatus.NEEDS_LOGIN,
                "LinkedIn showed a sign-in page. Run the app with --linkedin-login, sign in, then resume the source.")
            LinkedInPageKind.CHECKPOINT -> pause(sourceId, SourceStatus.PAUSED_CHECKPOINT,
                "LinkedIn showed a security check (CAPTCHA). Complete it with --linkedin-login, wait a while, then resume the source.")
            LinkedInPageKind.UNKNOWN -> log.warn(
                "LinkedIn search '{}' loaded {} but no job cards were found; LinkedIn may have changed its page " +
                    "(update LinkedInResultsParser.Selectors)", query.keywords, page.url,
            )
            LinkedInPageKind.NO_RESULTS -> log.info("LinkedIn search '{}' has no results", query.keywords)
            LinkedInPageKind.RESULTS -> if (result.skippedCards > 0) {
                log.warn("LinkedIn search '{}': skipped {} job cards without a readable title", query.keywords, result.skippedCards)
            }
        }
        return result.jobs
    }

    private fun loadWithRetry(url: String): LoadedPage {
        waitBetweenLoads()
        return try {
            loader.load(url).also { lastLoadAt = clock.instant() }
        } catch (e: Exception) {
            if (e is LinkedInSourcePausedException) throw e
            log.warn("Loading a LinkedIn search failed ({}); retrying once in {}", e.toString(), RETRY_BACKOFF)
            sleeper.sleep(RETRY_BACKOFF)
            loader.load(url).also { lastLoadAt = clock.instant() }
        }
    }

    private fun waitBetweenLoads() {
        val previous = lastLoadAt ?: return
        val wait = Duration.between(clock.instant(), previous.plus(properties.pauseBetweenSearches))
        if (!wait.isNegative && !wait.isZero) sleeper.sleep(wait)
    }

    private fun pause(sourceId: Long, status: SourceStatus, reason: String): Nothing {
        statuses.pause(sourceId, status, reason)
        throw LinkedInSourcePausedException(reason)
    }

    companion object {
        val MIN_INTERVAL: Duration = LinkedInProperties.MIN_POLL_INTERVAL
        val RETRY_BACKOFF: Duration = Duration.ofSeconds(5)
    }
}
