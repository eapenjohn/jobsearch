package com.jobsearch.controller

import com.jobsearch.dto.StatsDto
import com.jobsearch.service.stats.StatsService
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/** Dashboard numbers: new postings in the last 1/5/10 minutes, applied total and per-source counts. */
@RestController
@RequestMapping("/api/stats")
@io.swagger.v3.oas.annotations.tags.Tag(name = "Stats", description = "Dashboard counts")
class StatsController(private val stats: StatsService) {

    @GetMapping
    fun stats(): StatsDto = stats.stats()
}
