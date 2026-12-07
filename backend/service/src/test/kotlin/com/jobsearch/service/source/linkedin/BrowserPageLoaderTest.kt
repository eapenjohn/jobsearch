package com.jobsearch.service.source.linkedin

import com.microsoft.playwright.Route
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.time.Duration
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Real headless Chromium, but every request is answered by `page.route` from the anonymised fixtures:
 * nothing ever reaches linkedin.com.
 */
class BrowserPageLoaderTest {

    @TempDir lateinit var tmp: Path

    private fun fixture(name: String) = requireNotNull(javaClass.getResource("/linkedin/$name")).readText()

    private fun loaderServing(fixture: String, requests: MutableList<String>): BrowserPageLoader {
        val props = LinkedInBrowserProperties(profileDir = tmp.resolve("profile"), headless = true, navigationTimeout = Duration.ofSeconds(5))
        return BrowserPageLoader(LinkedInBrowser(props), props).apply {
            beforeNavigate = { page ->
                page.route("**/*") { route: Route ->
                    requests += route.request().url()
                    route.fulfill(Route.FulfillOptions().setStatus(200).setContentType("text/html").setBody(fixture(fixture)))
                }
            }
        }
    }

    @Test
    fun `loads a search page through the browser and parses the job cards`() {
        val requests = mutableListOf<String>()
        val url = "https://www.linkedin.com/jobs/search-results/?keywords=kotlin"

        val page = loaderServing("results-signed-in.html", requests).load(url)
        val result = LinkedInResultsParser.parse(page.html, page.url, Instant.now())

        assertEquals(url, page.url)
        assertEquals(listOf(url), requests.distinct(), "only the routed search URL was requested")
        assertEquals(LinkedInPageKind.RESULTS, result.kind)
        assertEquals(listOf("4200000001", "4200000002"), result.jobs.map { it.externalId })
    }

    @Test
    fun `scrolls the results list so lazily rendered cards are read too`() {
        val loader = loaderServing("results-lazy.html", mutableListOf()).apply { scrollPause = Duration.ofMillis(50) }

        val page = loader.load("https://www.linkedin.com/jobs/search-results/?keywords=example")
        val result = LinkedInResultsParser.parse(page.html, page.url, Instant.now())

        assertEquals(LinkedInPageKind.RESULTS, result.kind)
        assertEquals(25, result.jobs.size, "all 25 cards have content after scrolling")
        assertEquals(0, result.skippedCards)
    }

    @Test
    fun `without scrolling the lazy fixture shows only the first cards`() {
        // Guards the fixture itself: it must really be lazy, or the scrolling test proves nothing.
        val html = LinkedInBrowser(
            LinkedInBrowserProperties(profileDir = tmp.resolve("profile2"), headless = true, navigationTimeout = Duration.ofSeconds(5)),
        ).withPage { page ->
            page.setContent(fixture("results-lazy.html"))
            page.content()
        }
        val result = LinkedInResultsParser.parse(html, "https://www.linkedin.com/jobs/search-results/", Instant.now())
        assertTrue(result.jobs.size in 1..5, "only the visible cards: ${result.jobs.size}")
        assertTrue(result.skippedCards >= 20)
    }

    @Test
    fun `a login wall is returned for the adapter to detect`() {
        val page = loaderServing("login-wall.html", mutableListOf()).load("https://www.linkedin.com/jobs/search/?keywords=x")
        assertTrue(page.html.contains("session_key"))
        assertEquals(LinkedInPageKind.LOGIN_WALL, LinkedInResultsParser.parse(page.html, page.url, Instant.now()).kind)
    }

    companion object {
        @BeforeAll
        @JvmStatic
        fun requireChromium() {
            assumeTrue(LinkedInBrowser.isChromiumInstalled(), "Playwright Chromium is not installed. " + LinkedInBrowser.INSTALL_HINT)
        }
    }
}
