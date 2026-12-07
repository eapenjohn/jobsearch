package com.jobsearch.service.mapping

import com.jobsearch.dto.CreateJobSourceRequest
import com.jobsearch.dto.CreateSearchQueryRequest
import com.jobsearch.dto.JobSourceStatus
import com.jobsearch.dto.JobSourceType
import com.jobsearch.dto.UpdateJobSourceRequest
import com.jobsearch.repository.entity.JobPosting
import com.jobsearch.repository.entity.JobSource
import com.jobsearch.repository.entity.SearchQuery
import com.jobsearch.repository.entity.SourceStatus
import com.jobsearch.repository.entity.SourceType
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.data.domain.PageImpl
import org.springframework.data.domain.PageRequest
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MappersTest {

    private val created = Instant.parse("2026-12-01T10:00:00Z")
    private val source = JobSource(
        name = "LinkedIn",
        type = SourceType.LINKEDIN,
        enabled = true,
        pollIntervalSeconds = 120,
        createdAt = created,
        id = 7,
    )

    @Test
    fun `every SourceType has a matching JobSourceType and back`() {
        SourceType.entries.forEach { assertEquals(it, it.toDto().toEntity()) }
        assertEquals(SourceType.entries.map { it.name }, JobSourceType.entries.map { it.name })
    }

    @Test
    fun `every SourceStatus has a matching JobSourceStatus`() {
        SourceStatus.entries.forEach { assertEquals(it.name, it.toDto().name) }
        assertEquals(SourceStatus.entries.map { it.name }, JobSourceStatus.entries.map { it.name })
    }

    @Test
    fun `job source status fields map to dto`() {
        assertEquals(Triple(JobSourceStatus.ACTIVE, null, null), source.toDto().let { Triple(it.status, it.statusReason, it.statusChangedAt) })

        val changed = Instant.parse("2026-12-07T09:00:00Z")
        val paused = JobSource(
            name = "LinkedIn",
            type = SourceType.LINKEDIN,
            status = SourceStatus.NEEDS_LOGIN,
            statusReason = "LinkedIn showed a login page",
            statusChangedAt = changed,
            id = 8,
        )
        val dto = paused.toDto()
        assertEquals(JobSourceStatus.NEEDS_LOGIN, dto.status)
        assertEquals("LinkedIn showed a login page", dto.statusReason)
        assertEquals(changed, dto.statusChangedAt)
    }

    @Test
    fun `job source maps to dto and ref dto`() {
        val dto = source.toDto()
        assertEquals(7, dto.id)
        assertEquals("LinkedIn", dto.name)
        assertEquals(JobSourceType.LINKEDIN, dto.type)
        assertEquals(120, dto.pollIntervalSeconds)
        assertEquals(created, dto.createdAt)

        val ref = source.toRefDto()
        assertEquals(Triple(7L, "LinkedIn", JobSourceType.LINKEDIN), Triple(ref.id, ref.name, ref.type))
    }

    @Test
    fun `create source request becomes a new entity with trimmed name`() {
        val entity = CreateJobSourceRequest(name = "  Board  ", type = JobSourceType.LINKEDIN, enabled = false, pollIntervalSeconds = 300).toEntity()

        assertNull(entity.id)
        assertEquals("Board", entity.name)
        assertEquals(SourceType.LINKEDIN, entity.type)
        assertEquals(false, entity.enabled)
        assertEquals(300, entity.pollIntervalSeconds)
    }

    @Test
    fun `mapping an unvalidated create request fails clearly`() {
        val e = assertThrows<IllegalArgumentException> { CreateJobSourceRequest(name = "x").toEntity() }
        assertEquals("'type' is required; validate the request before mapping it", e.message)
    }

    @Test
    fun `update request changes only the fields that are set`() {
        val target = JobSource(name = "Old", type = SourceType.LINKEDIN, enabled = true, pollIntervalSeconds = 60, id = 1)

        UpdateJobSourceRequest(enabled = false).applyTo(target)
        assertEquals(Triple("Old", false, 60), Triple(target.name, target.enabled, target.pollIntervalSeconds))

        UpdateJobSourceRequest(name = " New ", pollIntervalSeconds = 90).applyTo(target)
        assertEquals(Triple("New", false, 90), Triple(target.name, target.enabled, target.pollIntervalSeconds))
    }

    @Test
    fun `search query maps both ways`() {
        val entity = CreateSearchQueryRequest(keywords = " kotlin ", location = "  ", remote = true).toEntity(source)
        assertEquals("kotlin", entity.keywords)
        assertNull(entity.location, "blank location is stored as null")
        assertEquals(true, entity.remote)

        entity.id = 3
        entity.createdAt = created
        val dto = entity.toDto()
        assertEquals(3, dto.id)
        assertEquals(7, dto.sourceId)
        assertEquals(created, dto.createdAt)
    }

    @Test
    fun `job posting maps every field`() {
        val posted = Instant.parse("2026-12-07T08:00:00Z")
        val discovered = Instant.parse("2026-12-07T09:00:00Z")
        val applied = Instant.parse("2026-12-07T09:30:00Z")
        val posting = JobPosting(
            source = source,
            externalId = "li-1",
            title = "Kotlin Developer",
            url = "https://example.com/1",
            discoveredAt = discovered,
            searchQuery = SearchQuery(source = source, keywords = "kotlin", id = 3),
            company = "Acme",
            location = "Remote",
            description = "desc",
            postedAt = posted,
            applied = true,
            appliedAt = applied,
            notes = "via referral",
            id = 42,
        )

        val dto = posting.toDto()

        assertEquals(42, dto.id)
        assertEquals(source.toRefDto(), dto.source)
        assertEquals("Kotlin Developer", dto.title)
        assertEquals("Acme", dto.company)
        assertEquals("Remote", dto.location)
        assertEquals("https://example.com/1", dto.url)
        assertEquals(posted, dto.postedAt)
        assertEquals(discovered, dto.discoveredAt)
        assertEquals(true, dto.applied)
        assertEquals(applied, dto.appliedAt)
        assertEquals("via referral", dto.notes)
    }

    @Test
    fun `mapping an unsaved entity fails clearly`() {
        val e = assertThrows<IllegalArgumentException> { JobSource(name = "x", type = SourceType.LINKEDIN).toDto() }
        assertEquals("JobSource has no id; save it before mapping to a DTO", e.message)
    }

    @Test
    fun `page maps to page response`() {
        val page = PageImpl(listOf(source), PageRequest.of(2, 5), 11)

        val response = page.toPageResponse { it.toRefDto() }

        assertEquals(listOf(source.toRefDto()), response.items)
        assertEquals(2, response.page)
        assertEquals(5, response.size)
        assertEquals(11, response.total)
        assertEquals(3, response.totalPages)
    }
}
