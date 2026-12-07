package com.jobsearch.app

import com.jobsearch.dto.JobSourceType
import com.jobsearch.dto.NewPostingsDto
import com.jobsearch.dto.SourceStatsDto
import com.jobsearch.repository.JobPostingRepository
import com.jobsearch.repository.JobSourceRepository
import com.jobsearch.repository.entity.JobPosting
import com.jobsearch.repository.entity.JobSource
import com.jobsearch.repository.entity.SourceType
import com.jobsearch.service.jobs.JobPostingService
import com.jobsearch.service.stats.StatsService
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Primary
import org.springframework.test.context.ActiveProfiles
import java.time.Duration
import java.time.Instant
import kotlin.test.assertEquals

@SpringBootTest
@ActiveProfiles("test")
class StatsServiceTest {

    @TestConfiguration
    class Clocks {
        @Bean @Primary
        fun mutableClock() = MutableClock(Instant.parse("2026-12-07T12:00:00Z"))
    }

    @Autowired lateinit var stats: StatsService
    @Autowired lateinit var jobs: JobPostingService
    @Autowired lateinit var clock: MutableClock
    @Autowired lateinit var sources: JobSourceRepository
    @Autowired lateinit var postings: JobPostingRepository

    private val now = Instant.parse("2026-12-07T12:00:00Z")
    private lateinit var linkedIn: JobSource
    private lateinit var demo: JobSource
    private lateinit var empty: JobSource

    @BeforeEach
    fun seed() {
        postings.deleteAll()
        sources.deleteAll()
        clock.set(now)
        linkedIn = sources.save(JobSource(name = "LinkedIn", type = SourceType.LINKEDIN))
        demo = sources.save(JobSource(name = "Demo", type = SourceType.FAKE))
        empty = sources.save(JobSource(name = "Empty", type = SourceType.FAKE, enabled = false))
        fun add(id: String, ago: Duration, source: JobSource, applied: Boolean = false) = postings.save(
            JobPosting(source = source, externalId = id, title = "Job $id", url = "https://example.com/$id",
                discoveredAt = now.minus(ago), applied = applied, appliedAt = if (applied) now else null),
        )
        add("30s", Duration.ofSeconds(30), linkedIn)
        add("60s", Duration.ofSeconds(60), linkedIn) // exactly on the 1-minute boundary: not counted
        add("3m", Duration.ofMinutes(3), demo)
        add("7m", Duration.ofMinutes(7), linkedIn, applied = true)
        add("2h", Duration.ofHours(2), demo, applied = true)
        add("3d", Duration.ofDays(3), linkedIn, applied = true)
    }

    @Test
    fun `stats match the data`() {
        val s = stats.stats()

        assertEquals(NewPostingsDto(lastMinute = 1, last5Minutes = 3, last10Minutes = 4), s.newPostings)
        assertEquals(3, s.totalApplied)
        assertEquals(
            listOf(
                SourceStatsDto(linkedIn.id!!, "LinkedIn", JobSourceType.LINKEDIN, totalPostings = 4, applied = 2),
                SourceStatsDto(demo.id!!, "Demo", JobSourceType.FAKE, totalPostings = 2, applied = 1),
                SourceStatsDto(empty.id!!, "Empty", JobSourceType.FAKE, totalPostings = 0, applied = 0),
            ),
            s.sources,
        )
        assertEquals(postings.count(), s.sources.sumOf { it.totalPostings })
        assertEquals(postings.findAll().count { it.applied }.toLong(), s.totalApplied)
    }

    @Test
    fun `time windows move with the clock`() {
        clock.advance(Duration.ofMinutes(4)) // ages: 4m30s, 5m, 7m, 11m, ...
        assertEquals(NewPostingsDto(lastMinute = 0, last5Minutes = 1, last10Minutes = 3), stats.stats().newPostings)

        clock.advance(Duration.ofMinutes(10))
        assertEquals(NewPostingsDto(0, 0, 0), stats.stats().newPostings)
    }

    @Test
    fun `stats follow mark and unmark`() {
        val fresh = postings.findAll().first { it.externalId == "30s" }
        jobs.markApplied(fresh.id!!, applied = true)
        assertEquals(4, stats.stats().totalApplied)
        assertEquals(3, stats.stats().sources.first { it.sourceId == linkedIn.id }.applied)

        jobs.markApplied(fresh.id!!, applied = false)
        val s = stats.stats()
        assertEquals(3, s.totalApplied)
        assertEquals(2, s.sources.first { it.sourceId == linkedIn.id }.applied)
    }

    @Test
    fun `empty database gives zero stats`() {
        postings.deleteAll()
        sources.deleteAll()
        val s = stats.stats()
        assertEquals(NewPostingsDto(0, 0, 0), s.newPostings)
        assertEquals(0, s.totalApplied)
        assertEquals(emptyList(), s.sources)
    }
}
