package com.jobsearch.service.polling

import org.springframework.boot.context.properties.ConfigurationProperties
import java.time.Duration

@ConfigurationProperties("jobsearch.polling")
data class PollingProperties(
    /** Turns the background scheduler on or off. Manual polls via the API work either way. */
    val enabled: Boolean = true,
    /**
     * How often the scheduler checks for due queries. Each query is actually polled according to its
     * source's poll_interval_seconds; the tick only bounds how late a due query can start.
     */
    val tick: Duration = Duration.ofSeconds(15),
)
