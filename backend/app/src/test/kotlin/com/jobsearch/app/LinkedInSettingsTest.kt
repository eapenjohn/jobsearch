package com.jobsearch.app

import com.jobsearch.service.source.linkedin.LinkedInProperties
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.core.env.Environment
import org.springframework.test.context.ActiveProfiles
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import java.time.Duration

/** linkedin.yml is imported by application.yml, so its settings are part of the app's configuration. */
@SpringBootTest
@ActiveProfiles("test")
class LinkedInSettingsTest {

    @Autowired lateinit var env: Environment
    @Autowired lateinit var properties: LinkedInProperties

    @Test
    fun `linkedin settings are loaded from linkedin yml with safe defaults`() {
        assertEquals("false", env.getProperty("jobsearch.sources.linkedin.enabled"))
        assertEquals("PT10M", env.getProperty("jobsearch.sources.linkedin.poll-interval"))
        assertEquals("PT5S", env.getProperty("jobsearch.sources.linkedin.pause-between-searches"))
        assertEquals("10", env.getProperty("jobsearch.sources.linkedin.max-searches"))
        assertNull(env.getProperty("jobsearch.sources.linkedin.searches[0].url"), "no searches configured by default")
    }

    @Test
    fun `linkedin yml is bound to LinkedInProperties`() {
        assertEquals(false, properties.enabled)
        assertEquals(Duration.ofMinutes(10), properties.pollInterval)
        assertEquals(Duration.ofSeconds(5), properties.pauseBetweenSearches)
        assertEquals(10, properties.maxSearches)
        assertTrue(properties.searches.isEmpty())
    }
}
