package com.jobsearch.service.stats

import com.jobsearch.dto.NewPostingsDto
import com.jobsearch.dto.SourceStatsDto
import com.jobsearch.dto.StatsDto
import com.jobsearch.repository.JobPostingFilter
import com.jobsearch.repository.JobPostingRepository
import com.jobsearch.repository.JobSourceRepository
import com.jobsearch.service.mapping.toDto
import org.springframework.data.domain.Sort
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Duration

/** Dashboard numbers for GET /api/stats, computed from the database on every call. */
@Service
class StatsService(
    private val postings: JobPostingRepository,
    private val sources: JobSourceRepository,
    private val clock: Clock,
) {
    @Transactional(readOnly = true)
    fun stats(): StatsDto {
        val now = clock.instant()
        fun discoveredWithin(window: Duration) =
            postings.countMatching(JobPostingFilter(discoveredAfter = now.minus(window)))

        val counts = postings.countPerSource().associateBy { it.sourceId }
        return StatsDto(
            newPostings = NewPostingsDto(
                lastMinute = discoveredWithin(Duration.ofMinutes(1)),
                last5Minutes = discoveredWithin(Duration.ofMinutes(5)),
                last10Minutes = discoveredWithin(Duration.ofMinutes(10)),
            ),
            totalApplied = postings.countMatching(JobPostingFilter(applied = true)),
            sources = sources.findAll(Sort.by("id")).map { source ->
                val id = requireNotNull(source.id)
                SourceStatsDto(
                    sourceId = id,
                    name = source.name,
                    type = source.type.toDto(),
                    totalPostings = counts[id]?.total ?: 0,
                    applied = counts[id]?.applied ?: 0,
                )
            },
        )
    }
}
