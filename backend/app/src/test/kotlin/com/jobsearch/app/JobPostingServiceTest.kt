package com.jobsearch.app

import com.jobsearch.repository.JobPostingRepository
import com.jobsearch.repository.JobSourceRepository
import com.jobsearch.repository.entity.JobPosting
import com.jobsearch.repository.entity.JobSource
import com.jobsearch.repository.entity.SourceType
import com.jobsearch.service.InvalidRequestException
import com.jobsearch.service.jobs.JobPostingService
import com.jobsearch.service.jobs.JobSearchCriteria
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Primary
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.test.context.ActiveProfiles
import java.time.Duration
import java.time.Instant
import kotlin.test.assertEquals

@SpringBootTest
@ActiveProfiles("test")
class JobPostingServiceTest {

    @TestConfiguration
    class Clocks {
        @Bean @Primary
        fun mutableClock() = MutableClock(Instant.parse("2026-12-07T12:00:00Z"))
    }

    @Autowired lateinit var service: JobPostingService
    @Autowired lateinit var clock: MutableClock
    @Autowired lateinit var sources: JobSourceRepository
    @Autowired lateinit var postings: JobPostingRepository

    private val now = Instant.parse("2026-12-07T12:00:00Z")
    private lateinit var linkedIn: JobSource
    private lateinit var other: JobSource

    @BeforeEach
    fun seed() {
        postings.deleteAll()
        sources.deleteAll()
        clock.set(now)
        linkedIn = sources.save(JobSource(name = "LinkedIn", type = SourceType.LINKEDIN))
        other = sources.save(JobSource(name = "Other", type = SourceType.LINKEDIN))
        fun add(id: String, ago: Duration, title: String = "Kotlin Developer", applied: Boolean = false, source: JobSource = linkedIn) =
            postings.save(JobPosting(source = source, externalId = id, title = title, url = "https://example.com/$id",
                company = "Acme", discoveredAt = now.minus(ago), applied = applied))
        add("30s", Duration.ofSeconds(30))
        add("3m", Duration.ofMinutes(3), title = "Java Engineer")
        add("7m", Duration.ofMinutes(7), applied = true)
        add("2h", Duration.ofHours(2), source = other)
        add("3d", Duration.ofDays(3))
    }

    private fun ids(criteria: JobSearchCriteria, pageable: PageRequest = PageRequest.of(0, 20)) =
        service.search(criteria, pageable).items.map { it.source.name + ":" + it.url.substringAfterLast('/') }

    private fun since(value: String) = ids(JobSearchCriteria(since = value)).map { it.substringAfter(':') }

    @Test
    fun `since keeps only postings discovered within the window, newest first`() {
        assertEquals(listOf("30s"), since("1m"))
        assertEquals(listOf("30s", "3m"), since("5m"))
        assertEquals(listOf("30s", "3m", "7m"), since("10m"))
        assertEquals(listOf("30s", "3m", "7m"), since("1h"))
        assertEquals(listOf("30s", "3m", "7m", "2h"), since("1d"))
        assertEquals(listOf("30s", "3m", "7m", "2h", "3d"), ids(JobSearchCriteria()).map { it.substringAfter(':') })
    }

    @Test
    fun `the window moves with the clock`() {
        clock.advance(Duration.ofMinutes(4)) // the 30s posting is now 4m30s old, the 3m one 7m old
        assertEquals(listOf("30s"), since("5m"))
    }

    @Test
    fun `filters combine with the time window`() {
        assertEquals(listOf("LinkedIn:7m"), ids(JobSearchCriteria(since = "1h", applied = true)))
        assertEquals(listOf("LinkedIn:30s", "LinkedIn:3m"), ids(JobSearchCriteria(since = "1h", applied = false)))
        assertEquals(listOf("Other:2h"), ids(JobSearchCriteria(sourceIds = listOf(other.id!!))))
        assertEquals(listOf("LinkedIn:3m"), ids(JobSearchCriteria(q = " java ")))
        assertEquals(5, ids(JobSearchCriteria(since = " ".trim(), sourceIds = emptyList(), q = "  ")).size, "blank filters are ignored")
    }

    @Test
    fun `invalid since is rejected`() {
        val e = assertThrows<InvalidRequestException> { service.search(JobSearchCriteria(since = "5 minutes"), PageRequest.of(0, 20)) }
        assertEquals("since", e.field)
    }

    @Test
    fun `paging is reported and the page size is capped`() {
        val page = service.search(JobSearchCriteria(), PageRequest.of(1, 2))
        assertEquals(1, page.page)
        assertEquals(2, page.size)
        assertEquals(5, page.total)
        assertEquals(listOf("https://example.com/7m", "https://example.com/2h"), page.items.map { it.url })

        assertEquals(100, service.search(JobSearchCriteria(), PageRequest.of(0, 1000)).size)
    }

    @Test
    fun `an explicit sort overrides the default`() {
        val oldestFirst = service.search(JobSearchCriteria(), PageRequest.of(0, 20, Sort.by("discoveredAt")))
        assertEquals("https://example.com/3d", oldestFirst.items.first().url)
    }
}
