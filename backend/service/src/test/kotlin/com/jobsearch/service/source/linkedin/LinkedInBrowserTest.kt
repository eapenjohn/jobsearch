package com.jobsearch.service.source.linkedin

import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.time.Clock
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Drives a real headless Chromium against local `file://` pages only: no network, never linkedin.com.
 * Skipped (not failed) when Playwright's Chromium isn't installed; see backend/README.md for the install command.
 */
class LinkedInBrowserTest {

    @TempDir lateinit var tmp: Path

    private val profile get() = tmp.resolve("profile")

    private fun page(name: String, body: String): String {
        val file = tmp.resolve("pages").also { Files.createDirectories(it) }.resolve(name)
        Files.writeString(file, "<!doctype html><html><head><title>$name</title></head><body>$body</body></html>")
        return file.toUri().toString()
    }

    private fun browser(
        loginUrl: String = "about:blank",
        loginTimeout: Duration = Duration.ofSeconds(20),
    ) = LinkedInBrowser(
        LinkedInBrowserProperties(
            profileDir = profile,
            headless = true,
            navigationTimeout = Duration.ofSeconds(10),
            loginUrl = loginUrl,
            loginSuccessUrl = ".*/home\\.html",
            loginTimeout = loginTimeout,
        ),
        Clock.systemUTC(),
    )

    @Test
    fun `withPage opens a context on the profile, loads a local page and closes it again`() {
        val url = page("hello.html", "<h1 id='greeting'>Hello from a local page</h1>")

        val text = browser().withPage { page ->
            page.navigate(url)
            page.textContent("#greeting")
        }

        assertEquals("Hello from a local page", text)
        assertTrue(Files.isDirectory(profile), "profile folder created")
        // Chromium holds a lock on the profile while it runs; a second launch would fail if the first stayed open.
        assertEquals("hello.html", browser().withPage { page -> page.navigate(url); page.title() })
    }

    @Test
    fun `the profile persists between two calls`() {
        val url = page("store.html", "<p>storage</p>")

        browser().withPage { page ->
            page.navigate(url)
            page.evaluate("localStorage.setItem('marker', 'kept')")
        }
        val marker = browser().withPage { page ->
            page.navigate(url)
            page.evaluate("localStorage.getItem('marker')")
        }

        assertEquals("kept", marker)
    }

    @Test
    fun `login waits for the sign-in and a later headless withPage on the same profile is still signed in`() {
        val home = page("home.html", "<p>signed in</p>")
        // Stands in for the LinkedIn login page: "signs in" (stores a session marker) and then redirects home.
        val login = page(
            "login.html",
            "<script>setTimeout(() => { localStorage.setItem('session', 'signed-in'); location.href = 'home.html'; }, 300)</script>",
        )

        assertEquals(LoginOutcome.SIGNED_IN, browser(loginUrl = login).login(headless = true))

        val session = browser().withPage { page ->
            page.navigate(home)
            page.evaluate("localStorage.getItem('session')")
        }
        assertEquals("signed-in", session)
    }

    @Test
    fun `login gives up after the login timeout when nobody signs in`() {
        val login = page("login.html", "<p>waiting for you</p>")

        val outcome = browser(loginUrl = login, loginTimeout = Duration.ofSeconds(1)).login(headless = true)

        assertEquals(LoginOutcome.TIMED_OUT, outcome)
    }

    @Test
    fun `login ends when the window is closed before signing in`() {
        val login = page("login.html", "<p>waiting for you</p>")

        // Closing the only tab is what happens when you close the login window.
        val outcome = browser(loginUrl = login).login(headless = true) { page -> page.close() }

        assertEquals(LoginOutcome.WINDOW_CLOSED, outcome)
    }

    companion object {
        @JvmStatic
        @BeforeAll
        fun requireChromium() {
            assumeTrue(LinkedInBrowser.isChromiumInstalled(), "Playwright Chromium is not installed. ${LinkedInBrowser.INSTALL_HINT}")
        }
    }
}
