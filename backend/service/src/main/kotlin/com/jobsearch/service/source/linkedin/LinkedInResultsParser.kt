package com.jobsearch.service.source.linkedin

import com.jobsearch.service.source.FetchedJob
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

/** What kind of page the browser ended up on. */
enum class LinkedInPageKind { RESULTS, NO_RESULTS, LOGIN_WALL, CHECKPOINT, UNKNOWN }

data class LinkedInParseResult(
    val kind: LinkedInPageKind,
    val jobs: List<FetchedJob>,
    /** Cards with a job id that were skipped because no title could be read from them. */
    val skippedCards: Int = 0,
)

/**
 * Reads job cards from a LinkedIn job-search results page (ADR 001).
 *
 * LinkedIn's markup changes often and differs between the signed-out (guest) and signed-in layouts, so the
 * parser relies on the most stable signals first and falls back through several selectors:
 * - **job id**: `data-job-id`, `data-occludable-job-id`, `data-entity-urn="urn:li:jobPosting:<id>"`,
 *   or a link to `/jobs/view/<id>`;
 * - **title / company / location**: elements whose class names mention title / subtitle or company / location,
 *   then the job link's text or `aria-label`;
 * - **posted time**: `<time datetime>` (a date) or relative text such as "5 minutes ago".
 * All selectors live in [Selectors] so they can be updated in one place when LinkedIn changes its pages.
 */
object LinkedInResultsParser {

    internal object Selectors {
        /** Elements that identify one job card by id. */
        const val CARD_ID_ATTRIBUTES = "[data-job-id], [data-occludable-job-id], [data-entity-urn*=jobPosting]"
        const val JOB_LINK = "a[href*='/jobs/view/']"
        /** Scrollable containers of the result list, in the signed-in layout; the loader scrolls the first one. */
        const val RESULTS_LIST = ".jobs-search-results-list, .scaffold-layout__list, [class*=jobs-search-results-list], main"
        val TITLE = listOf(".base-search-card__title", "[class*=job-card-list__title]", ".job-card-container__link strong", "[class*=title] strong", "h3")
        val COMPANY = listOf(".base-search-card__subtitle", "[class*=primary-description]", ".artdeco-entity-lockup__subtitle", "[class*=company-name]", "h4")
        val LOCATION = listOf(".job-search-card__location", "[class*=metadata-item]", ".artdeco-entity-lockup__caption", "[class*=location]")
        const val TIME = "time"
        /** Login page or "sign in to see more" wall. */
        const val LOGIN_FORM = "form input[name=session_key], form#join-form, .authwall-join-form, [data-tracking-control-name*=auth_wall]"
        /**
         * Security checkpoint / CAPTCHA. Not `form[action*=checkpoint]`: LinkedIn's normal sign-in form posts to
         * `/checkpoint/lg/login-submit`, so that would mistake the login page for a checkpoint.
         */
        const val CHECKPOINT = "#captcha-internal, iframe[src*=captcha], [class*=challenge-dialog], form[action*=challenge]"
        const val NO_RESULTS = ".jobs-search-no-results-banner, [class*=no-results], .jobs-search-two-pane__no-results-banner"
    }

    private val JOB_ID_IN_URL = Regex("""/jobs/view/(\d+)""")
    private val JOB_ID_IN_URN = Regex("""jobPosting:(\d+)""")
    private val CHECKPOINT_URL = Regex("""linkedin\.com/(checkpoint|captcha)/""")
    private val LOGIN_URL = Regex("""linkedin\.com/(login|uas/login|authwall|signup)""")

    /** Parses [html] loaded from [pageUrl]; [now] anchors relative times like "5 minutes ago". */
    fun parse(html: String, pageUrl: String, now: Instant): LinkedInParseResult {
        val doc = Jsoup.parse(html, pageUrl)
        val kind = classifyWithoutJobs(doc, pageUrl)
        if (kind == LinkedInPageKind.LOGIN_WALL || kind == LinkedInPageKind.CHECKPOINT) return LinkedInParseResult(kind, emptyList())

        val cards = findCards(doc)
        var skipped = 0
        val jobs = linkedMapOf<String, FetchedJob>()
        for (card in cards) {
            val job = parseCard(card, now)
            if (job == null) skipped++ else jobs.putIfAbsent(job.externalId, job)
        }
        val finalKind = when {
            jobs.isNotEmpty() -> LinkedInPageKind.RESULTS
            kind == LinkedInPageKind.NO_RESULTS -> LinkedInPageKind.NO_RESULTS
            else -> LinkedInPageKind.UNKNOWN
        }
        return LinkedInParseResult(finalKind, jobs.values.toList(), skipped)
    }

    /** Login wall first: the sign-in form itself refers to /checkpoint/, which must not count as a checkpoint. */
    private fun classifyWithoutJobs(doc: Document, pageUrl: String): LinkedInPageKind = when {
        LOGIN_URL.containsMatchIn(pageUrl) ||
            doc.selectFirst(Selectors.LOGIN_FORM) != null && doc.select(Selectors.JOB_LINK).isEmpty() -> LinkedInPageKind.LOGIN_WALL
        CHECKPOINT_URL.containsMatchIn(pageUrl) || doc.selectFirst(Selectors.CHECKPOINT) != null -> LinkedInPageKind.CHECKPOINT
        doc.selectFirst(Selectors.NO_RESULTS) != null -> LinkedInPageKind.NO_RESULTS
        else -> LinkedInPageKind.UNKNOWN
    }

    /** One element per job card: elements carrying a job id, or else the nearest list item around each job link. */
    private fun findCards(doc: Document): List<Element> {
        val withIds = doc.select(Selectors.CARD_ID_ATTRIBUTES)
            .filter { el -> el.parents().none { it.`is`(Selectors.CARD_ID_ATTRIBUTES) } } // outermost only
        if (withIds.isNotEmpty()) return withIds
        return doc.select(Selectors.JOB_LINK).map { link -> link.closest("li") ?: link.parent() ?: link }.distinct()
    }

    private fun parseCard(card: Element, now: Instant): FetchedJob? {
        val id = jobId(card) ?: return null
        val link = card.selectFirst(Selectors.JOB_LINK)
        val title = firstText(card, Selectors.TITLE)
            ?: link?.attr("aria-label")?.takeIf { it.isNotBlank() }
            ?: link?.text()?.takeIf { it.isNotBlank() }
            ?: return null
        return FetchedJob(
            externalId = id,
            title = clean(title).removeSuffix(" with verification").trim(),
            url = "https://www.linkedin.com/jobs/view/$id/",
            company = firstText(card, Selectors.COMPANY)?.let(::clean),
            location = firstText(card, Selectors.LOCATION)?.let(::clean),
            postedAt = postedAt(card, now),
        )
    }

    private fun jobId(card: Element): String? {
        listOf("data-job-id", "data-occludable-job-id").forEach { attr ->
            card.attr(attr).takeIf { it.matches(Regex("""\d+""")) }?.let { return it }
            card.selectFirst("[$attr]")?.attr(attr)?.takeIf { it.matches(Regex("""\d+""")) }?.let { return it }
        }
        (listOf(card) + card.select("[data-entity-urn]")).forEach { el ->
            JOB_ID_IN_URN.find(el.attr("data-entity-urn"))?.let { return it.groupValues[1] }
        }
        card.select(Selectors.JOB_LINK).forEach { a -> JOB_ID_IN_URL.find(a.attr("href"))?.let { return it.groupValues[1] } }
        return null
    }

    private fun firstText(card: Element, selectors: List<String>): String? =
        selectors.asSequence().mapNotNull { card.selectFirst(it)?.text()?.trim() }.firstOrNull { it.isNotEmpty() }

    private fun clean(text: String) = text.replace(Regex("""\s+"""), " ").trim()

    private fun postedAt(card: Element, now: Instant): Instant? {
        val time = card.selectFirst(Selectors.TIME)
        val relative = time?.text()?.let { RelativeTime.parse(it, now) }
            ?: card.select("[class*=listed], [class*=listdate], [class*=footer-item]").firstNotNullOfOrNull { RelativeTime.parse(it.text(), now) }
        if (relative != null) return relative
        return time?.attr("datetime")?.takeIf { it.isNotBlank() }?.let {
            runCatching { LocalDate.parse(it).atStartOfDay().toInstant(ZoneOffset.UTC) }.getOrNull()
        }
    }
}

/** Converts LinkedIn's relative times ("just now", "5 minutes ago", "Reposted 2 days ago") into an instant. */
object RelativeTime {
    private val PATTERN = Regex("""(\d+)\s*(second|minute|min|hour|hr|day|week|month)s?\.?\s+ago""", RegexOption.IGNORE_CASE)

    fun parse(text: String, now: Instant): Instant? {
        val t = text.trim()
        if (t.contains("just now", ignoreCase = true) || t.contains("moments ago", ignoreCase = true)) return now
        val m = PATTERN.find(t) ?: return null
        val n = m.groupValues[1].toLong()
        return when (m.groupValues[2].lowercase()) {
            "second" -> now.minusSeconds(n)
            "minute", "min" -> now.minus(n, ChronoUnit.MINUTES)
            "hour", "hr" -> now.minus(n, ChronoUnit.HOURS)
            "day" -> now.minus(n, ChronoUnit.DAYS)
            "week" -> now.minus(n * 7, ChronoUnit.DAYS)
            else -> now.minus(n * 30, ChronoUnit.DAYS)
        }
    }
}
