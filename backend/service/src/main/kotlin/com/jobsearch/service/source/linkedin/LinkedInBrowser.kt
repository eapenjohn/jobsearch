package com.jobsearch.service.source.linkedin

import com.microsoft.playwright.BrowserContext
import com.microsoft.playwright.BrowserType
import com.microsoft.playwright.Page
import com.microsoft.playwright.Playwright
import com.microsoft.playwright.PlaywrightException
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.nio.file.Files
import java.nio.file.Path

/**
 * The Chromium browser the LinkedIn source drives (ADR 001, docs/design/linkedin-scraper.md).
 *
 * - It uses a browser profile that is **already signed in** to LinkedIn ([LinkedInBrowserProperties.profileDir]).
 *   The app has no sign-in step: it never opens a login page and never enters, stores or sees credentials.
 * - Each call launches a **persistent context** on that profile and closes it afterwards, so no browser stays
 *   running between polls.
 * - Nothing is launched when the bean is created, so the app starts even if Chromium isn't installed.
 * - It's a plain Playwright Chromium: no stealth plugins, user-agent spoofing or other ways of hiding automation.
 * - Calls are serialised, because Chromium allows only one browser per profile folder.
 */
@Component
class LinkedInBrowser(
    private val properties: LinkedInBrowserProperties,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    /** Opens a page on the persistent profile (headless unless configured otherwise), runs [block], then closes everything. */
    @Synchronized
    fun <T> withPage(block: (Page) -> T): T {
        Files.createDirectories(properties.profileDir)
        return createPlaywright().use { playwright ->
            val context = launch(playwright.chromium())
            try {
                context.setDefaultNavigationTimeout(properties.navigationTimeout.toMillis().toDouble())
                block(context.pages().firstOrNull() ?: context.newPage())
            } finally {
                try {
                    context.close()
                } catch (e: PlaywrightException) {
                    log.debug("Browser context was already closed: {}", e.message)
                }
            }
        }
    }

    private fun launch(chromium: BrowserType): BrowserContext = try {
        chromium.launchPersistentContext(
            properties.profileDir,
            BrowserType.LaunchPersistentContextOptions().setHeadless(properties.headless),
        )
    } catch (e: PlaywrightException) {
        if (e.message?.contains("Executable doesn't exist") == true) {
            throw IllegalStateException("Chromium for Playwright is not installed. $INSTALL_HINT", e)
        }
        throw e
    }

    companion object {
        const val INSTALL_HINT = "Install it once from backend/ with: ./mvnw -pl service exec:java -e " +
            "-Dexec.mainClass=com.microsoft.playwright.CLI -Dexec.args=\"install chromium\""

        /**
         * Starts Playwright without its automatic browser download: Chromium is installed explicitly, once
         * (see [INSTALL_HINT]), never silently while the app runs.
         */
        fun createPlaywright(): Playwright =
            Playwright.create(Playwright.CreateOptions().setEnv(mapOf("PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD" to "1")))

        /** True when the Chromium build that matches this Playwright version is installed. Launches nothing. */
        fun isChromiumInstalled(): Boolean = try {
            createPlaywright().use { Files.isExecutable(Path.of(it.chromium().executablePath())) }
        } catch (e: Exception) {
            false
        }
    }
}
