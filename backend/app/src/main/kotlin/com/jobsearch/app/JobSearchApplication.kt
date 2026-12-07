package com.jobsearch.app

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication

/** Entry point. Scans every module under `com.jobsearch` (controller, service, repository). */
@SpringBootApplication(scanBasePackages = ["com.jobsearch"])
class JobSearchApplication

fun main(args: Array<String>) {
    runApplication<JobSearchApplication>(*args)
}
