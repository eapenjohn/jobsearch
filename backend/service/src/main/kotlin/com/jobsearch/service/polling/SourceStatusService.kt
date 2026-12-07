package com.jobsearch.service.polling

import com.jobsearch.repository.JobSourceRepository
import com.jobsearch.repository.entity.JobSource
import com.jobsearch.repository.entity.SourceStatus
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock

/**
 * Pauses and resumes polling of a source (ADR 001: "stop, don't push through").
 *
 * - An adapter pauses its source when it hits a login wall ([SourceStatus.NEEDS_LOGIN]) or a security
 *   checkpoint ([SourceStatus.PAUSED_CHECKPOINT]); [JobPollingService] then skips the source until it is resumed.
 * - A WARN is logged once, when the source is paused. The poller skips paused sources quietly, and pausing
 *   an already-paused source with the same status changes nothing, so the warning never repeats every tick.
 */
@Service
class SourceStatusService(
    private val sources: JobSourceRepository,
    private val clock: Clock,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    /** Pauses the source with a non-ACTIVE [status] and a human-readable [reason]. Returns the updated source. */
    @Transactional
    fun pause(sourceId: Long, status: SourceStatus, reason: String): JobSource {
        require(status != SourceStatus.ACTIVE) { "pause needs a paused status, not ACTIVE; use resume" }
        val source = load(sourceId)
        if (source.status == status) {
            log.debug("Source {} '{}' is already {}; not changing it", sourceId, source.name, status)
            return source
        }
        source.status = status
        source.statusReason = reason
        source.statusChangedAt = clock.instant()
        log.warn("Source {} '{}' paused as {}: {}. Polling stops until it is resumed.", sourceId, source.name, status, reason)
        return source
    }

    /**
     * Shows a [warning] on an ACTIVE source without pausing it (its `statusReason`, which the Sources page displays),
     * for problems that need your attention but shouldn't stop polling, such as a parser that keeps finding no jobs.
     * Does nothing on a paused source, whose reason says why it was paused.
     */
    @Transactional
    fun warn(sourceId: Long, warning: String) {
        val source = load(sourceId)
        if (source.status != SourceStatus.ACTIVE || source.statusReason == warning) return
        source.statusReason = warning
        source.statusChangedAt = clock.instant()
    }

    /** Removes a warning set by [warn] from an ACTIVE source. Does nothing on a paused source. */
    @Transactional
    fun clearWarning(sourceId: Long) {
        val source = load(sourceId)
        if (source.status != SourceStatus.ACTIVE || source.statusReason == null) return
        source.statusReason = null
        source.statusChangedAt = clock.instant()
    }

    /** Makes the source ACTIVE again, so the poller picks it up on its next tick. Returns the updated source. */
    @Transactional
    fun resume(sourceId: Long): JobSource {
        val source = load(sourceId)
        if (source.status == SourceStatus.ACTIVE) return source
        val previous = source.status
        source.status = SourceStatus.ACTIVE
        source.statusReason = null
        source.statusChangedAt = clock.instant()
        log.info("Source {} '{}' resumed (was {})", sourceId, source.name, previous)
        return source
    }

    private fun load(sourceId: Long): JobSource =
        sources.findById(sourceId).orElseThrow { SourceNotFoundException(sourceId) }
}
