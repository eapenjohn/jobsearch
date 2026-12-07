package com.jobsearch.service.jobs

import com.jobsearch.dto.JobPostingDto
import com.jobsearch.dto.PageResponse
import com.jobsearch.repository.JobPostingFilter
import com.jobsearch.repository.JobPostingRepository
import com.jobsearch.service.NotFoundException
import com.jobsearch.service.mapping.toDto
import com.jobsearch.service.mapping.toPageResponse
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Pageable
import org.springframework.data.domain.Sort
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock

/** Search criteria as received from the API; [since] is a raw duration string such as `5m`. */
data class JobSearchCriteria(
    val since: String? = null,
    val sourceIds: List<Long>? = null,
    val applied: Boolean? = null,
    val q: String? = null,
)

@Service
class JobPostingService(
    private val postings: JobPostingRepository,
    private val clock: Clock,
) {
    /**
     * Postings matching [criteria]. `since=5m` keeps postings *discovered* in the last 5 minutes
     * (strictly after now - 5m). Unsorted requests are sorted newest first; page size is capped.
     */
    @Transactional(readOnly = true)
    fun search(criteria: JobSearchCriteria, pageable: Pageable): PageResponse<JobPostingDto> {
        val filter = JobPostingFilter(
            sourceIds = criteria.sourceIds?.takeIf { it.isNotEmpty() },
            applied = criteria.applied,
            discoveredAfter = criteria.since?.takeIf { it.isNotBlank() }?.let { clock.instant().minus(SinceParser.parse(it)) },
            keyword = criteria.q?.trim()?.takeIf { it.isNotEmpty() },
        )
        return postings.search(filter, normalise(pageable)).toPageResponse { it.toDto() }
    }

    /** One posting by id. @throws NotFoundException if it does not exist. */
    @Transactional(readOnly = true)
    fun get(id: Long): JobPostingDto = postings.findById(id).orElseThrow { NotFoundException("Job posting", id) }.toDto()

    /**
     * Marks posting [id] as applied or not.
     * - Marking sets `appliedAt` to now; marking an already-applied posting keeps its original `appliedAt`.
     * - Unmarking clears `appliedAt`.
     * - A non-null [notes] replaces the notes (blank clears them); null leaves them unchanged.
     *
     * @throws NotFoundException if the posting does not exist.
     */
    @Transactional
    fun markApplied(id: Long, applied: Boolean, notes: String? = null): JobPostingDto {
        val posting = postings.findById(id).orElseThrow { NotFoundException("Job posting", id) }
        if (applied) {
            if (!posting.applied || posting.appliedAt == null) posting.appliedAt = clock.instant()
        } else {
            posting.appliedAt = null
        }
        posting.applied = applied
        notes?.let { posting.notes = it.trim().ifEmpty { null } }
        return postings.save(posting).toDto()
    }

    /** Applied postings, most recently applied first. Page size is capped; any sort in [pageable] is ignored. */
    @Transactional(readOnly = true)
    fun listApplied(pageable: Pageable): PageResponse<JobPostingDto> {
        val page = PageRequest.of(pageable.pageNumber, pageable.pageSize.coerceIn(1, MAX_PAGE_SIZE), APPLIED_SORT)
        return postings.search(JobPostingFilter(applied = true), page).toPageResponse { it.toDto() }
    }

    private fun normalise(pageable: Pageable): Pageable {
        val size = pageable.pageSize.coerceIn(1, MAX_PAGE_SIZE)
        val sort = if (pageable.sort.isSorted) pageable.sort else DEFAULT_SORT
        return PageRequest.of(pageable.pageNumber, size, sort)
    }

    companion object {
        const val MAX_PAGE_SIZE = 100
        val DEFAULT_SORT: Sort = Sort.by(Sort.Order.desc("discoveredAt"), Sort.Order.desc("id"))
        val APPLIED_SORT: Sort = Sort.by(Sort.Order.desc("appliedAt"), Sort.Order.desc("id"))
    }
}
