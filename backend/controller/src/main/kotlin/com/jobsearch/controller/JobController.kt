package com.jobsearch.controller

import com.jobsearch.dto.JobPostingDto
import com.jobsearch.dto.MarkAppliedRequest
import com.jobsearch.dto.PageResponse
import com.jobsearch.service.jobs.JobPostingService
import com.jobsearch.service.jobs.JobSearchCriteria
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/jobs")
@Tag(name = "Jobs", description = "Discovered job openings")
class JobController(private val jobs: JobPostingService) {

    @GetMapping
    @Operation(summary = "List and filter job openings, newest first")
    fun list(
        @Parameter(description = "Only postings discovered within this window: <n><s|m|h|d>, e.g. 1m, 5m, 10m, 1h, 1d")
        @RequestParam(required = false) since: String?,
        @Parameter(description = "Only these sources (repeat the parameter for several)")
        @RequestParam(name = "sourceId", required = false) sourceIds: List<Long>?,
        @Parameter(description = "true = applied only, false = not applied only; omit for all")
        @RequestParam(required = false) applied: Boolean?,
        @Parameter(description = "Case-insensitive text in title or company")
        @RequestParam(required = false) q: String?,
        @Parameter(description = "Zero-based page number") @RequestParam(defaultValue = "0") page: Int,
        @Parameter(description = "Page size, 1..100") @RequestParam(defaultValue = "20") size: Int,
    ): PageResponse<JobPostingDto> =
        jobs.search(JobSearchCriteria(since, sourceIds, applied, q), Paging.of(page, size))

    @GetMapping("/{id}")
    @Operation(summary = "One job opening")
    fun get(@PathVariable id: Long): JobPostingDto = jobs.get(id)

    @PatchMapping("/{id}/applied")
    @Operation(summary = "Mark or unmark a job as applied, optionally with notes")
    fun markApplied(@PathVariable id: Long, @Valid @RequestBody request: MarkAppliedRequest): JobPostingDto =
        jobs.markApplied(id, request.applied!!, request.notes)
}

@RestController
@RequestMapping("/api/applications")
@Tag(name = "Jobs")
class ApplicationsController(private val jobs: JobPostingService) {

    @GetMapping
    @Operation(summary = "Jobs marked as applied, most recently applied first")
    fun list(
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "20") size: Int,
    ): PageResponse<JobPostingDto> = jobs.listApplied(Paging.of(page, size))
}
