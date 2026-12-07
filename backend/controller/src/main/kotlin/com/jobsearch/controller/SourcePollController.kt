package com.jobsearch.controller

import com.jobsearch.dto.PollResultDto
import com.jobsearch.service.polling.JobPollingService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/** Manual trigger for polling one source. Unknown source → 404, disabled / not pollable → 409 (ApiExceptionHandler). */
@RestController
@RequestMapping("/api/sources")
@Tag(name = "Sources")
class SourcePollController(private val polling: JobPollingService) {

    @PostMapping("/{id}/poll")
    @Operation(summary = "Poll all enabled queries of a source now")
    fun poll(@PathVariable id: Long): PollResultDto {
        val summary = polling.pollSource(id)
        return PollResultDto(
            sourceId = id,
            queries = summary.queries.size,
            fetched = summary.fetched,
            saved = summary.saved,
            failedQueries = summary.failedQueries,
            durationMillis = summary.durationMillis,
            errors = summary.queries.mapNotNull { r -> r.error?.let { "query ${r.queryId}: $it" } },
        )
    }
}
