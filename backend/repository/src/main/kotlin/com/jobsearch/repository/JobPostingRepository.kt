package com.jobsearch.repository

import com.jobsearch.repository.entity.JobPosting
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.domain.Specification
import org.springframework.data.jpa.repository.EntityGraph
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.JpaSpecificationExecutor
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import java.time.Instant

interface JobPostingRepository : JpaRepository<JobPosting, Long>, JpaSpecificationExecutor<JobPosting> {

    /** De-duplication check used by the poller before saving a fetched posting. */
    fun existsBySourceIdAndExternalId(sourceId: Long, externalId: String): Boolean

    /** True when the source has any postings (it can then not be deleted). */
    fun existsBySourceId(sourceId: Long): Boolean

    @EntityGraph(attributePaths = ["source"])
    fun findByDiscoveredAtAfter(since: Instant, pageable: Pageable): Page<JobPosting>

    /** Filtered listing; loads each posting's source in the same query. */
    @EntityGraph(attributePaths = ["source"])
    override fun findAll(spec: Specification<JobPosting>, pageable: Pageable): Page<JobPosting>

    /** Convenience wrapper around [JobPostingSpecifications.matching]. */
    fun search(filter: JobPostingFilter, pageable: Pageable): Page<JobPosting> =
        findAll(JobPostingSpecifications.matching(filter), pageable)

    /** Number of postings matching [filter]. */
    fun countMatching(filter: JobPostingFilter): Long = count(JobPostingSpecifications.matching(filter))

    /** Posting and applied counts per source; sources without postings are not included. */
    @Query(
        """
        select p.source.id as sourceId, count(p) as total,
               coalesce(sum(case when p.applied = true then 1 else 0 end), 0) as applied
        from JobPosting p
        group by p.source.id
        """,
    )
    fun countPerSource(): List<SourcePostingCounts>

    /** Bulk delete of all postings of these sources; returns the number of rows deleted. */
    @Modifying
    @Query("delete from JobPosting p where p.source.id in :sourceIds")
    fun deleteAllBySourceIds(sourceIds: Collection<Long>): Int
}

/** Row returned by [JobPostingRepository.countPerSource]. */
interface SourcePostingCounts {
    val sourceId: Long
    val total: Long
    val applied: Long
}
