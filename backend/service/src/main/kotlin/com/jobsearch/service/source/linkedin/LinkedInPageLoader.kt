package com.jobsearch.service.source.linkedin

import com.microsoft.playwright.Page
import com.microsoft.playwright.TimeoutError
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

/**
 * Loads a page in the already signed-in LinkedIn browser profile:
 * 1. waits until job cards or another known page type appear (the search page is a single-page app);
 * 2. if job cards are shown, scrolls the results list down so lazily rendered cards get their content
 *    (the signed-in list only fills the cards near the viewport), at most [MAX_SCROLL_STEPS] steps;
 * 3. returns the HTML and the URL the browser ended up on.
 */
@Component
class BrowserPageLoader(
    private val browser: LinkedInBrowser,
    private val browserProperties: LinkedInBrowserProperties,
) : LinkedInPageLoader {

    /** Test hook, called with the page before navigating (e.g. to serve fixtures with `page.route`). */
    internal var beforeNavigate: (Page) -> Unit = {}

    /** Pause after each scroll step, so the page can render the cards that came into view. */
    internal var scrollPause: Duration = Duration.ofMillis(400)

    override fun load(url: String): LoadedPage = browser.withPage { page ->
        beforeNavigate(page)
        page.navigate(url)
        try {
            page.waitForSelector(
                READY_SELECTOR,
                Page.WaitForSelectorOptions().setTimeout(browserProperties.navigationTimeout.toMillis().toDouble()),
            )
        } catch (e: TimeoutError) {
            // Nothing recognisable appeared in time; parse whatever loaded (it is reported as UNKNOWN).
        }
        if (page.querySelector(LinkedInResultsParser.Selectors.JOB_LINK) != null) scrollResultsList(page)
        LoadedPage(page.content(), page.url())
    }

    /** Scrolls the results list one viewport at a time until its bottom, or [MAX_SCROLL_STEPS] steps. */
    private fun scrollResultsList(page: Page) {
        repeat(MAX_SCROLL_STEPS) {
            val atBottom = page.evaluate(SCROLL_STEP_JS, LinkedInResultsParser.Selectors.RESULTS_LIST) as? Boolean ?: true
            page.waitForTimeout(scrollPause.toMillis().toDouble())
            if (atBottom) return
        }
    }

    internal companion object {
        const val MAX_SCROLL_STEPS = 10

        /**
         * Scrolls the first scrollable results-list container (or the document) down by one viewport and returns
         * true when it was already at, or has reached, the bottom.
         */
        const val SCROLL_STEP_JS = """selector => {
            const candidates = Array.from(document.querySelectorAll(selector));
            const el = candidates.find(c => c.scrollHeight > c.clientHeight + 1) || document.scrollingElement;
            if (!el) return true;
            const before = el.scrollTop;
            el.scrollTop = before + el.clientHeight;
            return el.scrollTop === before || el.scrollTop + el.clientHeight >= el.scrollHeight - 1;
        }"""

        val READY_SELECTOR = listOf(
            LinkedInResultsParser.Selectors.JOB_LINK,
            LinkedInResultsParser.Selectors.NO_RESULTS,
            LinkedInResultsParser.Selectors.LOGIN_FORM,
            LinkedInResultsParser.Selectors.CHECKPOINT,
        ).joinToString(", ")
    }
}
