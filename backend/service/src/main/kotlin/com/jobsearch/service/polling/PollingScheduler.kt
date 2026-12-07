package com.jobsearch.service.polling

import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.annotation.Scheduled

/**
 * Background polling. Spring's default scheduler is single-threaded and fixedDelay waits for the
 * previous run to finish, so ticks never overlap; JobPollingService's lock also guards manual polls.
 * Disable with jobsearch.polling.enabled=false (the test profile does).
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnBooleanProperty(name = ["jobsearch.polling.enabled"], matchIfMissing = true)
class PollingScheduler(private val polling: JobPollingService) {

    @Scheduled(fixedDelayString = "\${jobsearch.polling.tick:PT15S}", initialDelayString = "\${jobsearch.polling.tick:PT15S}")
    fun tick() {
        polling.pollDue()
    }
}
