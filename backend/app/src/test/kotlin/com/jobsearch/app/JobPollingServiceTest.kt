package com.jobsearch.app

import com.jobsearch.repository.JobPostingRepository
import com.jobsearch.repository.JobSourceRepository
import com.jobsearch.repository.SearchQueryRepository
import com.jobsearch.repository.entity.JobSource
import com.jobsearch.repository.entity.SearchQuery
import com.jobsearch.repository.entity.SourceType
import com.jobsearch.service.polling.JobPollingService
import com.jobsearch.service.polling.SourceNotFoundException
import com.jobsearch.service.polling.SourceNotPollableException
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Primary
import org.springframework.test.context.ActiveProfiles
import java.time.Duration
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Poller + fake adapter (3 postings per query per minute) against the real Flyway schema. */
@SpringBootTest
@ActiveProfiles("test")
class JobPollingServiceTest {

    @TestConfiguration
    class Clocks {
        @Bean @Primary
        fun mutableClock() = MutableClock(Instant.parse("2026-12-07T10:00:05Z"))
    }

    @Autowired lateinit var polling: JobPollingService
    @Autowired lateinit var clock: MutableClock
    @Autowired lateinit var sources: JobSourceRepository
    @Autowired lateinit var queries: SearchQueryRepository
    @Autowired lateinit var postings: JobPostingRepository

    private val t0 = Instant.parse("2026-12-07T10:00:05Z")

    @BeforeEach
    fun clean() {
        postings.deleteAll()
        queries.deleteAll()
        sources.deleteAll()
        clock.set(t0)
    }

    private fun source(enabled: Boolean = true, intervalSeconds: Int = 60) = sources.save(
        JobSource(name = "Demo ${System.nanoTime()}", type = SourceType.FAKE, enabled = enabled, pollIntervalSeconds = intervalSeconds),
    )

    private fun query(source: JobSource, keywords: String = "kotlin", enabled: Boolean = true) =
        queries.save(SearchQuery(source = source, keywords = keywords, enabled = enabled))

    @Test
    fun `new postings are saved with discoveredAt = now and the query is marked as polled`() {
        val q = query(source())

        val summary = polling.pollDue()!!

        assertEquals(1, summary.queries.size)
        assertEquals(3, summary.fetched)
        assertEquals(3, summary.saved)
        val saved = postings.findAll()
        assertEquals(3, saved.size)
        saved.forEach {
            assertEquals(t0, it.discoveredAt)
            assertEquals(q.id, it.searchQuery?.id)
        }
        assertEquals(t0, queries.findById(q.id!!).get().lastPolledAt)
    }

    @Test
    fun `polling twice against the same data creates no duplicates`() {
        val s = source()
        query(s)

        polling.pollSource(s.id!!)
        clock.advance(Duration.ofSeconds(20)) // same minute: the fake source returns the same postings
        val second = polling.pollSource(s.id!!)

        assertEquals(3, second.fetched)
        assertEquals(0, second.saved)
        assertEquals(3, postings.count())
    }

    @Test
    fun `a query is not polled again until its source's interval has passed`() {
        query(source(intervalSeconds = 300))

        polling.pollDue()
        clock.advance(Duration.ofSeconds(299))
        assertTrue(polling.pollDue()!!.queries.isEmpty(), "not due yet")

        clock.advance(Duration.ofSeconds(1))
        val due = polling.pollDue()!!
        assertEquals(1, due.queries.size)
        assertEquals(3, due.saved, "a new minute brings new postings")
        assertEquals(6, postings.count())
    }

    @Test
    fun `a disabled source is never polled`() {
        val off = source(enabled = false)
        query(off)

        assertTrue(polling.pollDue()!!.queries.isEmpty())
        assertThrows<SourceNotPollableException> { polling.pollSource(off.id!!) }
        assertEquals(0, postings.count())
        assertNull(queries.findAllBySourceId(off.id!!).single().lastPolledAt)
    }

    @Test
    fun `a disabled query is skipped`() {
        val s = source()
        query(s, enabled = false)

        assertTrue(polling.pollDue()!!.queries.isEmpty())
        assertEquals(0, polling.pollSource(s.id!!).queries.size)
    }

    @Test
    fun `a failing query is reported and does not stop the others`() {
        val s = source()
        val bad = query(s, keywords = "simulate-failure")
        query(s, keywords = "kotlin")

        val summary = polling.pollSource(s.id!!)

        assertEquals(1, summary.failedQueries)
        assertEquals(3, summary.saved)
        assertTrue(summary.queries.single { it.failed }.error!!.contains("Simulated failure"))
        assertNotNull(queries.findById(bad.id!!).get().lastPolledAt, "failed query waits a full interval")
    }

    @Test
    fun `polling an unknown source fails clearly`() {
        assertThrows<SourceNotFoundException> { polling.pollSource(999_999) }
    }
}
