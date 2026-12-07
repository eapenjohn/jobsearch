package com.jobsearch.app

import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.core.env.Environment
import org.springframework.test.context.ActiveProfiles
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** linkedin.yml is imported by application.yml, so its settings are part of the app's configuration. */
@SpringBootTest
@ActiveProfiles("test")
class LinkedInSettingsTest {

    @Autowired lateinit var env: Environment

    @Test
    fun `linkedin settings are loaded from linkedin yml with safe defaults`() {
        assertEquals("false", env.getProperty("jobsearch.sources.linkedin.enabled"))
        assertEquals("PT10M", env.getProperty("jobsearch.sources.linkedin.poll-interval"))
        assertEquals("PT5S", env.getProperty("jobsearch.sources.linkedin.pause-between-searches"))
        assertEquals("10", env.getProperty("jobsearch.sources.linkedin.max-searches"))
        assertNull(env.getProperty("jobsearch.sources.linkedin.searches[0].url"), "no searches configured by default")
    }
}
