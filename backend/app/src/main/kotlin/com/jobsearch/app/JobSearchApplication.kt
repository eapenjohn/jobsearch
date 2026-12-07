package com.jobsearch.app

import org.springframework.boot.autoconfigure.AutoConfigurationPackage
import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.context.properties.ConfigurationPropertiesScan
import org.springframework.boot.runApplication

/**
 * Entry point. Scans every module under `com.jobsearch`:
 * - `scanBasePackages` picks up components (controllers, services, ...)
 * - `@AutoConfigurationPackage` makes JPA find entities and Spring Data repositories
 *   in `com.jobsearch.repository`, which is outside this class's own package.
 * - `@ConfigurationPropertiesScan` binds each module's `@ConfigurationProperties` (e.g. per-source settings).
 */
@SpringBootApplication(scanBasePackages = ["com.jobsearch"])
@AutoConfigurationPackage(basePackages = ["com.jobsearch"])
@ConfigurationPropertiesScan("com.jobsearch")
class JobSearchApplication

fun main(args: Array<String>) {
    runApplication<JobSearchApplication>(*args)
}
