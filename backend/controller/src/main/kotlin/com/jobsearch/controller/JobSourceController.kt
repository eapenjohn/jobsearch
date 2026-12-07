package com.jobsearch.controller

import com.jobsearch.dto.CreateJobSourceRequest
import com.jobsearch.dto.CreateSearchQueryRequest
import com.jobsearch.dto.JobSourceDto
import com.jobsearch.dto.SearchQueryDto
import com.jobsearch.dto.UpdateJobSourceRequest
import com.jobsearch.service.sources.JobSourceService
import com.jobsearch.service.sources.SearchQueryService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.servlet.support.ServletUriComponentsBuilder

@RestController
@RequestMapping("/api/sources")
@Tag(name = "Sources", description = "Job sources and the search queries polled on them")
class JobSourceController(
    private val sources: JobSourceService,
    private val queries: SearchQueryService,
) {
    @GetMapping
    @Operation(summary = "All job sources")
    fun list(): List<JobSourceDto> = sources.list()

    @GetMapping("/{id}")
    @Operation(summary = "One job source")
    fun get(@PathVariable id: Long): JobSourceDto = sources.get(id)

    @PostMapping
    @Operation(summary = "Create a job source")
    fun create(@Valid @RequestBody request: CreateJobSourceRequest): ResponseEntity<JobSourceDto> {
        val created = sources.create(request)
        val location = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}").buildAndExpand(created.id).toUri()
        return ResponseEntity.created(location).body(created)
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update a job source (only the fields that are set)")
    fun update(@PathVariable id: Long, @Valid @RequestBody request: UpdateJobSourceRequest): JobSourceDto =
        sources.update(id, request)

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete a job source and its queries (409 if it has job postings; disable it instead)")
    fun delete(@PathVariable id: Long) = sources.delete(id)

    @GetMapping("/{id}/queries")
    @Operation(summary = "Search queries of a source")
    fun listQueries(@PathVariable id: Long): List<SearchQueryDto> = queries.list(id)

    @PostMapping("/{id}/queries")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Add a search query to a source")
    fun createQuery(@PathVariable id: Long, @Valid @RequestBody request: CreateSearchQueryRequest): SearchQueryDto =
        queries.create(id, request)

    @DeleteMapping("/{id}/queries/{queryId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete a search query (its postings are kept)")
    fun deleteQuery(@PathVariable id: Long, @PathVariable queryId: Long) = queries.delete(id, queryId)
}
