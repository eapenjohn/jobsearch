package com.jobsearch.repository

import com.jobsearch.repository.entity.JobPosting
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.domain.Specification
import org.springframework.data.jpa.repository.EntityGraph
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.JpaSpecificationExecutor
import java.time.Instant

interface JobPostingRepository : JpaRepository<JobPosting, Long>, JpaSpecificationExecutor<JobPosting> {

    /** De-duplication check used by the poller before saving a fetched posting. */
    fun existsBySourceIdAndExternalId(sourceId: Long, externalId: String): Boolean

    @EntityGraph(attributePaths = ["source"])
    fun findByDiscoveredAtAfter(since: Instant, pageable: Pageable): Page<JobPosting>

    /** Filtered listing; loads each posting's source in the same query. */
    @EntityGraph(attributePaths = ["source"])
    override fun findAll(spec: Specification<JobPosting>, pageable: Pageable): Page<JobPosting>

    /** Convenience wrapper around [JobPostingSpecifications.matching]. */
    fun search(filter: JobPostingFilter, pageable: Pageable): Page<JobPosting> =
        findAll(JobPostingSpecifications.matching(filter), pageable)
}
