package com.jobsearch.app

import com.jobsearch.service.source.linkedin.LinkedInBrowser
import com.jobsearch.service.source.linkedin.LinkedInBrowserProperties
import com.jobsearch.service.source.linkedin.LinkedInLoginCommand
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.ActiveProfiles
import java.nio.file.Path
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The browser settings come from linkedin.yml, and the browser bean is created without launching Chromium. */
@SpringBootTest(properties = ["jobsearch.data-dir=build-test-data"])
@ActiveProfiles("test")
class LinkedInBrowserSettingsTest {

    @Autowired lateinit var properties: LinkedInBrowserProperties
    @Autowired lateinit var browser: LinkedInBrowser
    @Autowired lateinit var loginCommand: LinkedInLoginCommand

    @Test
    fun `browser settings are bound from linkedin yml with the profile under the data folder`() {
        assertEquals(Path.of("build-test-data", "browser", "linkedin"), properties.profileDir)
        assertTrue(properties.headless)
        assertEquals(Duration.ofSeconds(30), properties.navigationTimeout)
        assertEquals("https://www.linkedin.com/login", properties.loginUrl)
        assertNotNull(browser)
    }

    @Test
    fun `the login command only runs when asked for and leaves a normal start alone`() {
        assertTrue(LinkedInLoginCommand.isRequested(arrayOf("--linkedin-login")))
        assertFalse(LinkedInLoginCommand.isRequested(arrayOf("--spring.profiles.active=dev")))
        assertEquals(0, loginCommand.exitCode)
    }

    @Test
    fun `the default sign-in check matches LinkedIn pages reached after login but not the login page itself`() {
        val success = Regex(properties.loginSuccessUrl)
        assertTrue(success.matches("https://www.linkedin.com/feed/"))
        assertTrue(success.matches("https://www.linkedin.com/jobs/search/?keywords=kotlin"))
        assertFalse(success.matches("https://www.linkedin.com/login"))
        assertFalse(success.matches("https://www.linkedin.com/checkpoint/challenge/abc"))
    }
}
