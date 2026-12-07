package com.jobsearch.repository

import com.jobsearch.repository.entity.SearchQuery
import org.springframework.data.jpa.repository.EntityGraph
import org.springframework.data.jpa.repository.JpaRepository

interface SearchQueryRepository : JpaRepository<SearchQuery, Long> {
    /** Queries the poller should run: the query and its source are both enabled. */
    @EntityGraph(attributePaths = ["source"])
    fun findAllByEnabledTrueAndSourceEnabledTrue(): List<SearchQuery>

    fun findAllBySourceId(sourceId: Long): List<SearchQuery>

    /** Enabled queries of one source, for a manual poll of that source. */
    @EntityGraph(attributePaths = ["source"])
    fun findAllBySourceIdAndEnabledTrue(sourceId: Long): List<SearchQuery>
}
