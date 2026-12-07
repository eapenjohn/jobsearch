package com.jobsearch.service.sources

import com.jobsearch.dto.CreateSearchQueryRequest
import com.jobsearch.dto.SearchQueryDto
import com.jobsearch.repository.SearchQueryRepository
import com.jobsearch.repository.entity.SearchQuery
import com.jobsearch.service.NotFoundException
import com.jobsearch.service.mapping.toDto
import com.jobsearch.service.mapping.toEntity
import com.jobsearch.service.source.linkedin.ManagedSourceGuard
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** Search queries of one source. Every method checks that the source exists (404 otherwise). */
@Service
class SearchQueryService(
    private val sources: JobSourceService,
    private val queries: SearchQueryRepository,
) {
    @Transactional(readOnly = true)
    fun list(sourceId: Long): List<SearchQueryDto> {
        sources.find(sourceId)
        return queries.findAllBySourceId(sourceId).sortedBy { it.id }.map { it.toDto() }
    }

    @Transactional
    fun create(sourceId: Long, request: CreateSearchQueryRequest): SearchQueryDto {
        val source = sources.find(sourceId)
        ManagedSourceGuard.requireEditable(source) // LinkedIn searches come from linkedin.yml
        return queries.save(request.toEntity(source)).toDto()
    }

    /** Deletes the query; its postings stay and lose the link (ON DELETE SET NULL). */
    @Transactional
    fun delete(sourceId: Long, queryId: Long) {
        ManagedSourceGuard.requireEditable(sources.find(sourceId))
        val query: SearchQuery = queries.findById(queryId)
            .filter { it.source.id == sourceId }
            .orElseThrow { NotFoundException("Search query", queryId) }
        queries.delete(query)
    }
}
