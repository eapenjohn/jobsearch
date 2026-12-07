package com.jobsearch.app

import com.jobsearch.repository.JobPostingRepository
import com.jobsearch.repository.JobSourceRepository
import com.jobsearch.repository.SearchQueryRepository
import com.jobsearch.repository.entity.JobSource
import com.jobsearch.repository.entity.SearchQuery
import com.jobsearch.repository.entity.SourceStatus
import com.jobsearch.repository.entity.SourceType
import com.jobsearch.service.polling.JobPollingService
import com.jobsearch.service.polling.SourceNotPollableException
import com.jobsearch.service.source.linkedin.LinkedInPageLoader
import com.jobsearch.service.source.linkedin.LoadedPage
import com.jobsearch.service.source.linkedin.Sleeper
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Primary
import org.springframework.test.context.ActiveProfiles
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The LinkedIn adapter inside the real poller and database, with the browser replaced by fixtures:
 * no request ever goes to LinkedIn.
 */
@SpringBootTest
@ActiveProfiles("test")
class LinkedInAdapterPollingTest {

    /** Serves fixture pages; [next] decides what the next load returns (or throws). */
    class FixtureLoader : LinkedInPageLoader {
        val requested = mutableListOf<String>()
        var next: (String) -> LoadedPage = { page("results-guest.html", it) }
        override fun load(url: String): LoadedPage = next(url).also { requested += url }
    }

    class RecordingSleeper : Sleeper {
        val sleeps = mutableListOf<Duration>()
        override fun sleep(duration: Duration) { sleeps += duration }
    }

    @TestConfiguration
    class Fakes {
        @Bean @Primary fun fixtureLoader() = FixtureLoader()
        @Bean @Primary fun recordingSleeper() = RecordingSleeper()
        @Bean @Primary fun mutableClock() = MutableClock(Instant.parse("2026-12-07T12:00:00Z"))
    }

    @Autowired lateinit var polling: JobPollingService
    @Autowired lateinit var loader: FixtureLoader
    @Autowired lateinit var sleeper: RecordingSleeper
    @Autowired lateinit var clock: MutableClock
    @Autowired lateinit var sources: JobSourceRepository
    @Autowired lateinit var queries: SearchQueryRepository
    @Autowired lateinit var postings: JobPostingRepository

    private lateinit var linkedIn: JobSource
    private val searchUrl = "https://www.linkedin.com/jobs/search-results/?keywords=kotlin"

    @BeforeEach
    fun setUp() {
        clock.set(Instant.parse("2026-12-07T12:00:00Z"))
        loader.requested.clear()
        loader.next = { page("results-guest.html", it) }
        sleeper.sleeps.clear()
        // The startup sync created the (disabled) LinkedIn source from the test profile's empty linkedin.yml.
        linkedIn = sources.findAllByType(SourceType.LINKEDIN).single().apply {
            enabled = true
            status = SourceStatus.ACTIVE
            statusReason = null
        }.let { sources.save(it) }
        queries.save(SearchQuery(source = linkedIn, keywords = "kotlin-berlin", searchUrl = searchUrl, configKey = "kotlin-berlin"))
    }

    @AfterEach
    fun tearDown() {
        postings.deleteAll(postings.findAll().filter { it.source.id == linkedIn.id })
        queries.deleteAll(queries.findAllBySourceId(linkedIn.id!!))
        sources.save(sources.findById(linkedIn.id!!).get().apply { enabled = false; status = SourceStatus.ACTIVE; statusReason = null })
    }

    @Test
    fun `a poll stores the job cards from the configured search URL`() {
        val summary = polling.pollSource(linkedIn.id!!)

        assertEquals(listOf(searchUrl), loader.requested)
        assertEquals(2, summary.saved)
        val stored = postings.findAll().filter { it.source.id == linkedIn.id }.sortedBy { it.externalId }
        assertEquals(listOf("4100000001", "4100000002"), stored.map { it.externalId })
        assertEquals("https://www.linkedin.com/jobs/view/4100000001/", stored.first().url)
        assertEquals("Kotlin Developer", stored.first().title)
    }

    @Test
    fun `never polls a search more than once per 5 minutes, and later polls add no duplicates`() {
        polling.pollSource(linkedIn.id!!)

        clock.advance(Duration.ofMinutes(4))
        val tooSoon = polling.pollSource(linkedIn.id!!)
        assertEquals(0, tooSoon.fetched)
        assertEquals(1, loader.requested.size, "LinkedIn was not contacted again within 5 minutes")

        clock.advance(Duration.ofMinutes(1))
        val later = polling.pollSource(linkedIn.id!!)
        assertEquals(2, later.fetched)
        assertEquals(0, later.saved, "same jobs: no duplicates")
        assertEquals(2, loader.requested.size)
    }

    @Test
    fun `a login wall pauses the source and polling stops`() {
        loader.next = { page("login-wall.html", "https://www.linkedin.com/authwall?trk=x") }

        val summary = polling.pollSource(linkedIn.id!!)

        assertEquals(1, summary.failedQueries)
        assertTrue(summary.queries.single().error!!.contains("--linkedin-login"))
        val paused = sources.findById(linkedIn.id!!).get()
        assertEquals(SourceStatus.NEEDS_LOGIN, paused.status)
        assertTrue(paused.statusReason!!.contains("sign-in page"))

        clock.advance(Duration.ofHours(1))
        assertTrue(polling.pollDue()!!.queries.none { it.sourceId == linkedIn.id }, "a paused source is not polled")
        assertThrows<SourceNotPollableException> { polling.pollSource(linkedIn.id!!) }
        assertEquals(1, loader.requested.size)
    }

    @Test
    fun `a security checkpoint pauses the source`() {
        loader.next = { page("checkpoint.html", it) }

        polling.pollSource(linkedIn.id!!)

        assertEquals(SourceStatus.PAUSED_CHECKPOINT, sources.findById(linkedIn.id!!).get().status)
    }

    @Test
    fun `a failed page load is retried once after a short wait`() {
        var attempts = 0
        loader.next = { url -> if (++attempts == 1) throw IllegalStateException("net::ERR_TIMED_OUT") else page("results-guest.html", url) }

        val summary = polling.pollSource(linkedIn.id!!)

        assertEquals(2, attempts)
        assertEquals(2, summary.saved)
        assertTrue(Duration.ofSeconds(5) in sleeper.sleeps)
    }

    @Test
    fun `searches are spaced by pause-between-searches`() {
        queries.save(SearchQuery(source = linkedIn, keywords = "remote-backend",
            searchUrl = "https://www.linkedin.com/jobs/search/?keywords=backend", configKey = "remote-backend"))

        polling.pollSource(linkedIn.id!!)

        assertEquals(2, loader.requested.size)
        assertEquals(listOf(Duration.ofSeconds(5)), sleeper.sleeps, "one pause between the two searches (default PT5S)")
    }

    companion object {
        /** Fixtures live with the parser tests in the service module (tests run from backend/app). */
        fun page(name: String, url: String) =
            LoadedPage(Files.readString(Path.of("../service/src/test/resources/linkedin", name)), url)
    }
}
