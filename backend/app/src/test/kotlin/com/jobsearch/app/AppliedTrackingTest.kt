package com.jobsearch.app

import com.jobsearch.repository.JobPostingRepository
import com.jobsearch.repository.JobSourceRepository
import com.jobsearch.repository.entity.JobPosting
import com.jobsearch.repository.entity.JobSource
import com.jobsearch.repository.entity.SourceType
import com.jobsearch.service.NotFoundException
import com.jobsearch.service.jobs.JobPostingService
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
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@SpringBootTest
@ActiveProfiles("test")
class AppliedTrackingTest {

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
    private lateinit var a: JobPosting
    private lateinit var b: JobPosting
    private lateinit var c: JobPosting

    @BeforeEach
    fun seed() {
        postings.deleteAll()
        sources.deleteAll()
        clock.set(now)
        val source = sources.save(JobSource(name = "LinkedIn", type = SourceType.LINKEDIN))
        fun add(id: String) = postings.save(
            JobPosting(source = source, externalId = id, title = "Job $id", url = "https://example.com/$id",
                discoveredAt = now.minus(Duration.ofHours(1))),
        )
        a = add("a")
        b = add("b")
        c = add("c")
    }

    private fun reload(p: JobPosting) = postings.findById(p.id!!).orElseThrow()

    @Test
    fun `marking sets applied and appliedAt from the clock`() {
        val dto = service.markApplied(a.id!!, applied = true, notes = "Sent CV")

        assertTrue(dto.applied)
        assertEquals(now, dto.appliedAt)
        assertEquals("Sent CV", dto.notes)
        val stored = reload(a)
        assertTrue(stored.applied)
        assertEquals(now, stored.appliedAt)
        assertEquals("Sent CV", stored.notes)
    }

    @Test
    fun `mark then unmark leaves a consistent not-applied state`() {
        service.markApplied(a.id!!, applied = true)
        clock.advance(Duration.ofMinutes(3))
        val dto = service.markApplied(a.id!!, applied = false)

        assertFalse(dto.applied)
        assertNull(dto.appliedAt)
        val stored = reload(a)
        assertFalse(stored.applied)
        assertNull(stored.appliedAt, "appliedAt is cleared when unmarked")
        assertEquals(0, service.listApplied(PageRequest.of(0, 20)).total)

        // Marking again starts a new appliedAt.
        clock.advance(Duration.ofMinutes(2))
        assertEquals(now.plus(Duration.ofMinutes(5)), service.markApplied(a.id!!, applied = true).appliedAt)
    }

    @Test
    fun `unmarking a posting that was never applied is a no-op`() {
        val dto = service.markApplied(b.id!!, applied = false)
        assertFalse(dto.applied)
        assertNull(dto.appliedAt)
    }

    @Test
    fun `marking an applied posting again keeps the original appliedAt`() {
        service.markApplied(a.id!!, applied = true)
        clock.advance(Duration.ofMinutes(10))
        assertEquals(now, service.markApplied(a.id!!, applied = true, notes = "Follow-up sent").appliedAt)
        assertEquals("Follow-up sent", reload(a).notes)
    }

    @Test
    fun `notes are replaced when given, kept when null and cleared when blank`() {
        service.markApplied(a.id!!, applied = true, notes = "  first  ")
        assertEquals("first", reload(a).notes)

        service.markApplied(a.id!!, applied = true, notes = null)
        assertEquals("first", reload(a).notes, "null leaves notes unchanged")

        service.markApplied(a.id!!, applied = false, notes = "second")
        assertEquals("second", reload(a).notes, "notes can be updated while unmarking")

        service.markApplied(a.id!!, applied = false, notes = "   ")
        assertNull(reload(a).notes, "blank clears notes")
    }

    @Test
    fun `listApplied returns applied postings, most recently applied first, with paging`() {
        service.markApplied(b.id!!, applied = true)
        clock.advance(Duration.ofMinutes(1))
        service.markApplied(c.id!!, applied = true)
        clock.advance(Duration.ofMinutes(1))
        service.markApplied(a.id!!, applied = true)

        val all = service.listApplied(PageRequest.of(0, 20, Sort.by("title")))
        assertEquals(listOf("Job a", "Job c", "Job b"), all.items.map { it.title }, "sorted by appliedAt desc; requested sort ignored")
        assertEquals(3, all.total)

        val page1 = service.listApplied(PageRequest.of(1, 2))
        assertEquals(1, page1.page)
        assertEquals(2, page1.size)
        assertEquals(3, page1.total)
        assertEquals(2, page1.totalPages)
        assertEquals(listOf("Job b"), page1.items.map { it.title })

        assertEquals(100, service.listApplied(PageRequest.of(0, 1000)).size, "page size is capped")
    }

    @Test
    fun `unknown id throws NotFoundException`() {
        val e = assertThrows<NotFoundException> { service.markApplied(987654, applied = true) }
        assertEquals(987654, e.id)
        assertEquals("Job posting 987654 does not exist", e.message)
    }
}
