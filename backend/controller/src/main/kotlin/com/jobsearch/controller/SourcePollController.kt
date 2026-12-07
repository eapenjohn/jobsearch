package com.jobsearch.controller

import com.jobsearch.dto.PollResultDto
import com.jobsearch.service.polling.JobPollingService
import com.jobsearch.service.polling.SourceNotFoundException
import com.jobsearch.service.polling.SourceNotPollableException
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException

/** Manual trigger for polling one source; handy for testing. Error bodies get the common format in #11. */
@RestController
@RequestMapping("/api/sources")
class SourcePollController(private val polling: JobPollingService) {

    @PostMapping("/{id}/poll")
    fun poll(@PathVariable id: Long): PollResultDto {
        val summary = try {
            polling.pollSource(id)
        } catch (e: SourceNotFoundException) {
            throw ResponseStatusException(HttpStatus.NOT_FOUND, e.message, e)
        } catch (e: SourceNotPollableException) {
            throw ResponseStatusException(HttpStatus.CONFLICT, e.message, e)
        }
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
