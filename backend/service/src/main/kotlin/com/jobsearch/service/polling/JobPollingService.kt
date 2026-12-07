package com.jobsearch.service.polling

import com.jobsearch.repository.JobPostingRepository
import com.jobsearch.repository.JobSourceRepository
import com.jobsearch.repository.SearchQueryRepository
import com.jobsearch.repository.entity.JobPosting
import com.jobsearch.repository.entity.SearchQuery
import com.jobsearch.repository.entity.SourceStatus
import com.jobsearch.service.source.FetchedJob
import com.jobsearch.service.source.JobSourceRegistry
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionTemplate
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Polls search queries through their source's adapter and stores postings that haven't been seen before.
 *
 * - Fetching happens outside any database transaction (a source may be slow, e.g. a browser);
 *   saving and updating `last_polled_at` happen in one short transaction per query.
 * - Postings are de-duplicated on (source, externalId), both within one fetch and against the database.
 * - A failing query is logged and still marked as polled, so it waits a full interval before retrying,
 *   and never stops the other queries.
 * - One lock serialises all polls, so scheduled and manual polls never overlap.
 */
@Service
class JobPollingService(
    private val queries: SearchQueryRepository,
    private val sources: JobSourceRepository,
    private val postings: JobPostingRepository,
    private val registry: JobSourceRegistry,
    private val transactions: TransactionTemplate,
    private val clock: Clock,
) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val lock = ReentrantLock()

    /**
     * Polls every enabled query (of an enabled, ACTIVE source) whose interval has elapsed. Skips if a poll is running.
     * Paused sources (see [SourceStatusService]) are skipped quietly; the warning was logged when they were paused.
     */
    fun pollDue(): PollSummary? {
        if (!lock.tryLock()) {
            log.debug("Skipping scheduled poll: another poll is still running")
            return null
        }
        try {
            val now = clock.instant()
            val due = queries.findAllByEnabledTrueAndSourceEnabledTrueAndSourceStatus(SourceStatus.ACTIVE)
                .filter { isDue(it, now) }
            return pollAll(due)
        } finally {
            lock.unlock()
        }
    }

    /** Polls all enabled queries of one source right away, regardless of their interval. */
    fun pollSource(sourceId: Long): PollSummary = lock.withLock {
        val source = sources.findById(sourceId).orElseThrow { SourceNotFoundException(sourceId) }
        if (!source.enabled) throw SourceNotPollableException(sourceId, "the source is disabled")
        if (source.status != SourceStatus.ACTIVE) {
            val reason = source.statusReason?.let { ": $it" } ?: ""
            throw SourceNotPollableException(sourceId, "the source is paused (${source.status}$reason); resume it first")
        }
        if (registry.find(source.type) == null) {
            throw SourceNotPollableException(sourceId, "no adapter is available for type ${source.type}")
        }
        pollAll(queries.findAllBySourceIdAndEnabledTrue(sourceId))
    }

    internal fun isDue(query: SearchQuery, now: Instant): Boolean {
        val last = query.lastPolledAt ?: return true
        val interval = Duration.ofSeconds(query.source.pollIntervalSeconds.toLong())
        return !now.isBefore(last.plus(interval))
    }

    private fun pollAll(due: List<SearchQuery>): PollSummary {
        val started = System.nanoTime()
        val results = due.mapNotNull { pollQuery(it) }
        val summary = PollSummary(results, Duration.ofNanos(System.nanoTime() - started).toMillis())
        if (results.isNotEmpty()) {
            log.info(
                "Poll finished: {} queries, {} fetched, {} new, {} failed in {} ms",
                results.size, summary.fetched, summary.saved, summary.failedQueries, summary.durationMillis,
            )
        }
        return summary
    }

    /** Returns null when the query was skipped (no adapter for its source type). */
    private fun pollQuery(query: SearchQuery): QueryPollResult? {
        val queryId = requireNotNull(query.id)
        val source = query.source
        val sourceId = requireNotNull(source.id)
        val adapter = registry.find(source.type)
        if (adapter == null) {
            log.warn("Skipping query {} on source '{}': no adapter for type {}", queryId, source.name, source.type)
            return null
        }

        val started = System.nanoTime()
        val fetched = try {
            adapter.fetch(query, query.lastPolledAt)
        } catch (e: Exception) {
            log.warn("Query {} '{}' on source '{}' failed: {}", queryId, query.keywords, source.name, e.toString())
            markPolled(queryId, clock.instant())
            return QueryPollResult(queryId, sourceId, fetched = 0, saved = 0, error = e.message ?: e.javaClass.simpleName)
        }

        val saved = save(queryId, fetched, clock.instant())
        log.info(
            "Polled query {} '{}' on source '{}': fetched {}, new {} in {} ms",
            queryId, query.keywords, source.name, fetched.size, saved,
            Duration.ofNanos(System.nanoTime() - started).toMillis(),
        )
        return QueryPollResult(queryId, sourceId, fetched = fetched.size, saved = saved)
    }

    private fun save(queryId: Long, fetched: List<FetchedJob>, now: Instant): Int = transactions.execute {
        val query = queries.findById(queryId).orElseThrow()
        val source = query.source
        val sourceId = requireNotNull(source.id)
        var saved = 0
        for (job in fetched.distinctBy { it.externalId }) {
            if (postings.existsBySourceIdAndExternalId(sourceId, job.externalId)) continue
            postings.save(
                JobPosting(
                    source = source,
                    searchQuery = query,
                    externalId = job.externalId,
                    title = job.title,
                    url = job.url,
                    company = job.company,
                    location = job.location,
                    description = job.description,
                    postedAt = job.postedAt,
                    discoveredAt = now,
                ),
            )
            saved++
        }
        query.lastPolledAt = now
        saved
    } ?: 0

    private fun markPolled(queryId: Long, now: Instant) {
        transactions.executeWithoutResult { queries.findById(queryId).ifPresent { it.lastPolledAt = now } }
    }
}
