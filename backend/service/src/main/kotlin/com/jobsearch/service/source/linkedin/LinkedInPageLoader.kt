package com.jobsearch.service.source.linkedin

import com.microsoft.playwright.Page
import com.microsoft.playwright.PlaywrightException
import org.springframework.stereotype.Component
import java.time.Duration

/** A loaded page: its HTML and the URL the browser ended up on (LinkedIn may redirect to a login wall). */
data class LoadedPage(val html: String, val url: String)

/** Loads one LinkedIn search page. Abstracted so tests can serve fixtures instead of contacting LinkedIn. */
fun interface LinkedInPageLoader {
    fun load(url: String): LoadedPage
}

/** Waits between two LinkedIn page loads. A bean so tests can avoid real sleeping. */
fun interface Sleeper {
    fun sleep(duration: Duration)
}

@Component
class ThreadSleeper : Sleeper {
    override fun sleep(duration: Duration) {
        if (!duration.isZero && !duration.isNegative) Thread.sleep(duration.toMillis())
    }
}

/** Loads a page in the persistent LinkedIn browser profile and waits until job cards or a known page type appear. */
@Component
class BrowserPageLoader(
    private val browser: LinkedInBrowser,
    private val browserProperties: LinkedInBrowserProperties,
) : LinkedInPageLoader {

    /** Test hook, called with the page before navigating (e.g. to serve fixtures with `page.route`). */
    internal var beforeNavigate: (Page) -> Unit = {}

    override fun load(url: String): LoadedPage = browser.withPage { page ->
        beforeNavigate(page)
        page.navigate(url)
        try {
            page.waitForSelector(
                READY_SELECTOR,
                Page.WaitForSelectorOptions().setTimeout(browserProperties.navigationTimeout.toMillis().toDouble()),
            )
        } catch (e: PlaywrightException) {
            // Nothing recognisable appeared in time; parse whatever loaded (it is reported as UNKNOWN).
        }
        LoadedPage(page.content(), page.url())
    }

    private companion object {
        val READY_SELECTOR = listOf(
            LinkedInResultsParser.Selectors.JOB_LINK,
            LinkedInResultsParser.Selectors.NO_RESULTS,
            LinkedInResultsParser.Selectors.LOGIN_FORM,
            LinkedInResultsParser.Selectors.CHECKPOINT,
        ).joinToString(", ")
    }
}
