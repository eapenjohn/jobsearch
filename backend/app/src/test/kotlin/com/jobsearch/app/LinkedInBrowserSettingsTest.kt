package com.jobsearch.app

import com.jobsearch.service.source.linkedin.LinkedInBrowser
import com.jobsearch.service.source.linkedin.LinkedInBrowserProperties
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.ApplicationContext
import org.springframework.test.context.ActiveProfiles
import java.nio.file.Path
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The browser settings come from linkedin.yml, and the browser bean is created without launching Chromium. */
@SpringBootTest(properties = ["jobsearch.data-dir=build-test-data"])
@ActiveProfiles("test")
class LinkedInBrowserSettingsTest {

    @Autowired lateinit var properties: LinkedInBrowserProperties
    @Autowired lateinit var browser: LinkedInBrowser
    @Autowired lateinit var context: ApplicationContext

    @Test
    fun `browser settings are bound from linkedin yml with the profile under the data folder`() {
        assertEquals(Path.of("build-test-data", "browser", "linkedin"), properties.profileDir)
        assertTrue(properties.headless)
        assertEquals(Duration.ofSeconds(30), properties.navigationTimeout)
        assertNotNull(browser)
    }

    @Test
    fun `the app has no sign-in command, it only uses an already signed-in profile`() {
        assertTrue(runCatching { Class.forName("com.jobsearch.service.source.linkedin.LinkedInLoginCommand") }.isFailure)
        assertTrue(context.getBeanNamesForType(LinkedInBrowser::class.java).size == 1)
    }
}
