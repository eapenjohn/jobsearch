package com.jobsearch.app

import com.jobsearch.service.source.linkedin.LinkedInLoginCommand
import org.springframework.boot.SpringApplication
import org.springframework.boot.autoconfigure.AutoConfigurationPackage
import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.context.properties.ConfigurationPropertiesScan
import org.springframework.boot.runApplication
import kotlin.system.exitProcess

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
    if (LinkedInLoginCommand.isRequested(args)) {
        // One-off setup command: sign in to LinkedIn in a visible browser, then exit (ADR 001, #33).
        val context = runApplication<JobSearchApplication>(*args, *LinkedInLoginCommand.LOGIN_RUN_ARGS)
        exitProcess(SpringApplication.exit(context))
    }
    runApplication<JobSearchApplication>(*args)
}
