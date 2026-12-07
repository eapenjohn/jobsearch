package com.jobsearch.repository

import com.jobsearch.repository.entity.SearchQuery
import com.jobsearch.repository.entity.SourceStatus
import org.springframework.data.jpa.repository.EntityGraph
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query

interface SearchQueryRepository : JpaRepository<SearchQuery, Long> {
    /** Queries the poller should run: the query and its source are both enabled, and the source has [status] (ACTIVE). */
    @EntityGraph(attributePaths = ["source"])
    fun findAllByEnabledTrueAndSourceEnabledTrueAndSourceStatus(status: SourceStatus): List<SearchQuery>

    fun findAllBySourceId(sourceId: Long): List<SearchQuery>

    /** Enabled queries of one source, for a manual poll of that source. */
    @EntityGraph(attributePaths = ["source"])
    fun findAllBySourceIdAndEnabledTrue(sourceId: Long): List<SearchQuery>

    /** Bulk delete of all queries of these sources; returns the number of rows deleted. */
    @Modifying
    @Query("delete from SearchQuery q where q.source.id in :sourceIds")
    fun deleteAllBySourceIds(sourceIds: Collection<Long>): Int
}
