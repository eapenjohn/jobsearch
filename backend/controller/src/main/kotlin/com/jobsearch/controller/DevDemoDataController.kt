package com.jobsearch.controller

import com.jobsearch.dto.DemoDataClearedDto
import com.jobsearch.service.dev.DemoDataService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.context.annotation.Profile
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/** Development helpers. Only registered in the dev profile; in any other profile these paths return 404. */
@RestController
@RequestMapping("/api/dev")
@Profile("dev")
@Tag(name = "Dev", description = "Development helpers (dev profile only)")
class DevDemoDataController(private val demoData: DemoDataService) {

    @DeleteMapping("/demo-data")
    @Operation(summary = "Delete all demo (FAKE) sources with their searches and postings; backs up the database first")
    fun clearDemoData(): DemoDataClearedDto = demoData.clearDemoData()
}
