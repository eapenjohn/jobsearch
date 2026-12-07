package com.jobsearch.service.source.linkedin

import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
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

    private fun browser() = LinkedInBrowser(
        LinkedInBrowserProperties(profileDir = profile, headless = true, navigationTimeout = Duration.ofSeconds(10)),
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
    fun `cookies saved in the profile are reused by the next call, as the signed-in session is`() {
        val url = page("site.html", "<p>site</p>")

        browser().withPage { page ->
            page.navigate(url)
            page.context().addCookies(listOf(
                com.microsoft.playwright.options.Cookie("li_at", "session-value").setDomain("example.test").setPath("/")
                    .setExpires((System.currentTimeMillis() / 1000 + 3600).toDouble()),
            ))
        }
        val names = browser().withPage { page -> page.context().cookies().map { it.name } }

        assertTrue("li_at" in names, "a persistent cookie survives closing the browser")
    }

    companion object {
        @JvmStatic
        @BeforeAll
        fun requireChromium() {
            assumeTrue(LinkedInBrowser.isChromiumInstalled(), "Playwright Chromium is not installed. ${LinkedInBrowser.INSTALL_HINT}")
        }
    }
}
