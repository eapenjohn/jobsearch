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
import java.time.Clock

/** How a `linkedin-login` session ended. */
enum class LoginOutcome { SIGNED_IN, WINDOW_CLOSED, TIMED_OUT }

/**
 * The Chromium browser the LinkedIn source drives (ADR 001).
 *
 * - Each call launches a **persistent context** on [LinkedInBrowserProperties.profileDir] and closes it afterwards,
 *   so no browser stays running between polls. The profile keeps the session cookies from `linkedin-login`.
 * - Nothing is launched when the bean is created, so the app starts even if Chromium isn't installed.
 * - It's a plain Playwright Chromium: no stealth plugins, user-agent spoofing or other ways of hiding automation.
 * - Calls are serialised, because Chromium allows only one browser per profile folder.
 */
@Component
class LinkedInBrowser(
    private val properties: LinkedInBrowserProperties,
    private val clock: Clock,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    /** Opens a page on the persistent profile (headless unless configured otherwise), runs [block], then closes everything. */
    @Synchronized
    fun <T> withPage(block: (Page) -> T): T = withContext(properties.headless) { context ->
        block(context.pages().firstOrNull() ?: context.newPage())
    }

    /**
     * Opens a browser on the persistent profile at [LinkedInBrowserProperties.loginUrl] and waits until you have
     * signed in by hand (a tab reaches [LinkedInBrowserProperties.loginSuccessUrl]), you close the window, or
     * [LinkedInBrowserProperties.loginTimeout] passes. It never sees or stores the password: LinkedIn's own page
     * handles the sign-in, and only the resulting session cookies stay in the profile.
     *
     * @param headless `false` (a visible window) for the real command; tests pass `true`.
     * @param onOpened test hook, called once the login page is open (e.g. to close it like a user would).
     */
    @Synchronized
    fun login(headless: Boolean = false, onOpened: (Page) -> Unit = {}): LoginOutcome {
        val successUrl = Regex(properties.loginSuccessUrl)
        var closed = false
        return try {
            withContext(headless) { context ->
                context.onClose { closed = true }
                val page = context.pages().firstOrNull() ?: context.newPage()
                page.navigate(properties.loginUrl)
                onOpened(page)
                awaitSignIn(context, successUrl)
            }
        } catch (e: PlaywrightException) {
            // Closing the last window closes the browser, which ends any pending call with an exception.
            if (closed || isClosedError(e)) LoginOutcome.WINDOW_CLOSED else throw e
        }
    }

    private fun awaitSignIn(context: BrowserContext, successUrl: Regex): LoginOutcome {
        val deadline = clock.instant().plus(properties.loginTimeout)
        while (true) {
            val pages = context.pages()
            when {
                pages.isEmpty() -> return LoginOutcome.WINDOW_CLOSED
                pages.any { successUrl.matches(it.url()) } -> return LoginOutcome.SIGNED_IN
                clock.instant().isAfter(deadline) -> return LoginOutcome.TIMED_OUT
            }
            // Lets Playwright process browser events (navigations, closed tabs) while waiting.
            pages.first().waitForTimeout(POLL_MILLIS)
        }
    }

    private fun <T> withContext(headless: Boolean, block: (BrowserContext) -> T): T {
        Files.createDirectories(properties.profileDir)
        return createPlaywright().use { playwright ->
            val context = launch(playwright.chromium(), headless)
            try {
                context.setDefaultNavigationTimeout(properties.navigationTimeout.toMillis().toDouble())
                block(context)
            } finally {
                try {
                    context.close()
                } catch (e: PlaywrightException) {
                    log.debug("Browser context was already closed: {}", e.message)
                }
            }
        }
    }

    private fun launch(chromium: BrowserType, headless: Boolean): BrowserContext = try {
        chromium.launchPersistentContext(
            properties.profileDir,
            BrowserType.LaunchPersistentContextOptions().setHeadless(headless),
        )
    } catch (e: PlaywrightException) {
        if (e.message?.contains("Executable doesn't exist") == true) {
            throw IllegalStateException("Chromium for Playwright is not installed. $INSTALL_HINT", e)
        }
        throw e
    }

    private fun isClosedError(e: PlaywrightException) =
        e.message?.let { it.contains("closed", ignoreCase = true) || it.contains("Target crashed") } == true

    companion object {
        private const val POLL_MILLIS = 500.0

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
