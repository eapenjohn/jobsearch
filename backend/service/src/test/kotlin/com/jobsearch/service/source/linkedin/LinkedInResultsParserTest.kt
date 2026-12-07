package com.jobsearch.service.source.linkedin

import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LinkedInResultsParserTest {

    private val now = Instant.parse("2026-12-07T12:00:00Z")
    private val searchUrl = "https://www.linkedin.com/jobs/search-results/?keywords=kotlin"

    private fun fixture(name: String) =
        requireNotNull(javaClass.getResource("/linkedin/$name")) { "missing fixture $name" }.readText()

    private fun parse(name: String, url: String = searchUrl) = LinkedInResultsParser.parse(fixture(name), url, now)

    @Test
    fun `guest results page`() {
        val result = parse("results-guest.html")

        assertEquals(LinkedInPageKind.RESULTS, result.kind)
        assertEquals(2, result.jobs.size, "the promoted card without a job id is ignored")
        assertEquals(0, result.skippedCards)
        val (first, second) = result.jobs
        assertEquals("4100000001", first.externalId)
        assertEquals("Kotlin Developer", first.title)
        assertEquals("Acme", first.company)
        assertEquals("Berlin, Germany", first.location)
        assertEquals("https://www.linkedin.com/jobs/view/4100000001/", first.url, "canonical url, no tracking parameters")
        assertEquals(now.minus(5, ChronoUnit.MINUTES), first.postedAt)
        assertEquals("4100000002", second.externalId)
        assertEquals("Backend Engineer (Java/Kotlin)", second.title)
        assertEquals("Globex", second.company)
        assertEquals("Remote", second.location)
        assertEquals(now.minus(2, ChronoUnit.DAYS), second.postedAt)
    }

    @Test
    fun `signed-in results page, duplicates kept once`() {
        val result = parse("results-signed-in.html")

        assertEquals(LinkedInPageKind.RESULTS, result.kind)
        assertEquals(listOf("4200000001", "4200000002"), result.jobs.map { it.externalId })
        val (first, second) = result.jobs
        assertEquals("Senior Kotlin Engineer", first.title)
        assertEquals("Initech", first.company)
        assertEquals("Amsterdam, Netherlands (Hybrid)", first.location)
        assertEquals(now.minus(12, ChronoUnit.MINUTES), first.postedAt)
        assertEquals("Platform Engineer", second.title)
        assertEquals("Umbrella", second.company)
        assertEquals(now.minus(3, ChronoUnit.HOURS), second.postedAt)
        assertTrue(result.jobs.all { it.url.matches(Regex("""https://www\.linkedin\.com/jobs/view/\d+/""")) })
    }

    @Test
    fun `page kinds without jobs`() {
        assertEquals(LinkedInPageKind.NO_RESULTS, parse("no-results.html").kind)
        assertEquals(LinkedInPageKind.LOGIN_WALL, parse("login-wall.html").kind)
        assertEquals(LinkedInPageKind.CHECKPOINT, parse("checkpoint.html").kind)
        assertTrue(parse("checkpoint.html").jobs.isEmpty())
    }

    @Test
    fun `the page url alone identifies login walls and checkpoints`() {
        val empty = "<html><body></body></html>"
        assertEquals(LinkedInPageKind.LOGIN_WALL, LinkedInResultsParser.parse(empty, "https://www.linkedin.com/authwall?trk=x", now).kind)
        assertEquals(LinkedInPageKind.LOGIN_WALL, LinkedInResultsParser.parse(empty, "https://www.linkedin.com/login?redirect=1", now).kind)
        assertEquals(LinkedInPageKind.CHECKPOINT, LinkedInResultsParser.parse(empty, "https://www.linkedin.com/checkpoint/challenge/abc", now).kind)
        assertEquals(LinkedInPageKind.UNKNOWN, LinkedInResultsParser.parse(empty, searchUrl, now).kind)
    }

    @Test
    fun `a job link alone is enough to find a card`() {
        val html = """<ul><li><a href="/jobs/view/999/">Data Engineer</a><span class="job-card-location">Paris</span></li></ul>"""
        val job = LinkedInResultsParser.parse(html, searchUrl, now).jobs.single()
        assertEquals("999", job.externalId)
        assertEquals("Data Engineer", job.title)
        assertEquals("Paris", job.location)
        assertNull(job.postedAt)
    }

    @ParameterizedTest
    @CsvSource(
        "just now,0",
        "5 minutes ago,300",
        "1 minute ago,60",
        "30 seconds ago,30",
        "3 hours ago,10800",
        "Reposted 2 days ago,172800",
        "1 week ago,604800",
        "2 hr. ago,7200",
    )
    fun `relative times`(text: String, secondsAgo: Long) {
        assertEquals(now.minusSeconds(secondsAgo), RelativeTime.parse(text, now))
    }

    @Test
    fun `unknown time text gives null`() {
        assertNull(RelativeTime.parse("Be an early applicant", now))
    }
}
