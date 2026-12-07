package com.jobsearch.app

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.jobsearch.repository.JobPostingRepository
import com.jobsearch.repository.JobSourceRepository
import com.jobsearch.repository.SearchQueryRepository
import com.jobsearch.repository.entity.JobSource
import com.jobsearch.repository.entity.SearchQuery
import com.jobsearch.repository.entity.SourceStatus
import com.jobsearch.repository.entity.SourceType
import com.jobsearch.service.polling.JobPollingService
import com.jobsearch.service.polling.SourceNotFoundException
import com.jobsearch.service.polling.SourceNotPollableException
import com.jobsearch.service.polling.SourceStatusService
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Primary
import org.springframework.test.context.ActiveProfiles
import java.time.Duration
import java.time.Instant
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Pausing and resuming a source (#36), against the poller, the fake adapter and the real Flyway schema. */
@SpringBootTest
@ActiveProfiles("test")
class SourceStatusServiceTest {

    @TestConfiguration
    class Clocks {
        @Bean @Primary
        fun mutableClock() = MutableClock(Instant.parse("2026-12-07T10:00:05Z"))
    }

    @Autowired lateinit var status: SourceStatusService
    @Autowired lateinit var polling: JobPollingService
    @Autowired lateinit var clock: MutableClock
    @Autowired lateinit var sources: JobSourceRepository
    @Autowired lateinit var queries: SearchQueryRepository
    @Autowired lateinit var postings: JobPostingRepository

    private val t0 = Instant.parse("2026-12-07T10:00:05Z")
    private val logs = ListAppender<ILoggingEvent>()
    private val watched = listOf(SourceStatusService::class.java, JobPollingService::class.java)
        .map { LoggerFactory.getLogger(it) as Logger }

    @BeforeEach
    fun setUp() {
        postings.deleteAll()
        queries.deleteAll()
        sources.deleteAll()
        clock.set(t0)
        logs.start()
        watched.forEach { it.addAppender(logs) }
    }

    @AfterEach
    fun tearDown() {
        watched.forEach { it.detachAppender(logs) }
        logs.stop()
    }

    private fun sourceWithQuery(): JobSource {
        val source = sources.save(JobSource(name = "Demo ${System.nanoTime()}", type = SourceType.FAKE))
        queries.save(SearchQuery(source = source, keywords = "kotlin"))
        return source
    }

    private fun reload(source: JobSource) = sources.findById(source.id!!).get()

    private fun warnings() = logs.list.filter { it.level == Level.WARN }

    @ParameterizedTest
    @EnumSource(value = SourceStatus::class, names = ["NEEDS_LOGIN", "PAUSED_CHECKPOINT"])
    fun `a paused source is skipped by the scheduled and the manual poll`(paused: SourceStatus) {
        val source = sourceWithQuery()

        status.pause(source.id!!, paused, "test reason")

        assertTrue(polling.pollDue()!!.queries.isEmpty(), "scheduled poll skips it")
        val e = assertThrows<SourceNotPollableException> { polling.pollSource(source.id!!) }
        assertContains(e.message!!, "paused ($paused: test reason)")
        assertEquals(0, postings.count())
        assertNull(queries.findAllBySourceId(source.id!!).single().lastPolledAt)
    }

    @Test
    fun `a warning shows on an active source without pausing it, and can be cleared`() {
        val source = sourceWithQuery()

        status.warn(source.id!!, "parser finds no cards")
        assertEquals(SourceStatus.ACTIVE, reload(source).status)
        assertEquals("parser finds no cards", reload(source).statusReason)
        assertEquals(1, polling.pollDue()!!.queries.size, "still polled")

        status.clearWarning(source.id!!)
        assertNull(reload(source).statusReason)
    }

    @Test
    fun `a warning never replaces the reason a source was paused for`() {
        val source = sourceWithQuery()
        status.pause(source.id!!, SourceStatus.NEEDS_LOGIN, "signed out")

        status.warn(source.id!!, "parser finds no cards")
        status.clearWarning(source.id!!)

        assertEquals(SourceStatus.NEEDS_LOGIN, reload(source).status)
        assertEquals("signed out", reload(source).statusReason)
    }

    @Test
    fun `pausing records status, reason and the time from the clock`() {
        val source = sourceWithQuery()

        status.pause(source.id!!, SourceStatus.NEEDS_LOGIN, "LinkedIn showed a login page")

        val saved = reload(source)
        assertEquals(SourceStatus.NEEDS_LOGIN, saved.status)
        assertEquals("LinkedIn showed a login page", saved.statusReason)
        assertEquals(t0, saved.statusChangedAt)
    }

    @Test
    fun `resuming restores polling and clears the reason`() {
        val source = sourceWithQuery()
        status.pause(source.id!!, SourceStatus.PAUSED_CHECKPOINT, "security check")
        assertTrue(polling.pollDue()!!.queries.isEmpty())

        clock.advance(Duration.ofMinutes(30))
        status.resume(source.id!!)

        val saved = reload(source)
        assertEquals(SourceStatus.ACTIVE, saved.status)
        assertNull(saved.statusReason)
        assertEquals(t0.plus(Duration.ofMinutes(30)), saved.statusChangedAt)
        val summary = polling.pollDue()!!
        assertEquals(1, summary.queries.size)
        assertEquals(3, summary.saved)
        assertEquals(1, polling.pollSource(source.id!!).queries.size, "manual poll works again too")
    }

    @Test
    fun `the WARN is logged once when paused, not on every tick or repeated pause`() {
        val source = sourceWithQuery()

        status.pause(source.id!!, SourceStatus.NEEDS_LOGIN, "login page")
        repeat(3) {
            clock.advance(Duration.ofMinutes(1))
            polling.pollDue()
            status.pause(source.id!!, SourceStatus.NEEDS_LOGIN, "login page again")
        }

        val warn = warnings().single()
        assertContains(warn.formattedMessage, "paused as NEEDS_LOGIN: login page")
        assertEquals(t0, reload(source).statusChangedAt, "a repeated pause changes nothing")
        assertEquals("login page", reload(source).statusReason)
    }

    @Test
    fun `switching to another paused status warns again`() {
        val source = sourceWithQuery()

        status.pause(source.id!!, SourceStatus.NEEDS_LOGIN, "login page")
        status.pause(source.id!!, SourceStatus.PAUSED_CHECKPOINT, "captcha")

        assertEquals(2, warnings().size)
        assertEquals(SourceStatus.PAUSED_CHECKPOINT, reload(source).status)
    }

    @Test
    fun `resuming an active source changes nothing`() {
        val source = sourceWithQuery()

        status.resume(source.id!!)

        assertEquals(SourceStatus.ACTIVE, reload(source).status)
        assertNull(reload(source).statusChangedAt)
    }

    @Test
    fun `pause rejects ACTIVE and unknown sources`() {
        val source = sourceWithQuery()
        assertThrows<IllegalArgumentException> { status.pause(source.id!!, SourceStatus.ACTIVE, "x") }
        assertThrows<SourceNotFoundException> { status.pause(999_999, SourceStatus.NEEDS_LOGIN, "x") }
        assertThrows<SourceNotFoundException> { status.resume(999_999) }
    }
}
