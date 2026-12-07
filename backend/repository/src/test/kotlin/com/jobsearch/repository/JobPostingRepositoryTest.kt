package com.jobsearch.repository

import com.jobsearch.repository.entity.JobSource
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// ddl-auto=validate: Hibernate checks every entity against the Flyway V1 schema.
@DataJpaTest(properties = ["spring.jpa.hibernate.ddl-auto=validate"])
class JobPostingRepositoryTest {

    @Autowired lateinit var sources: JobSourceRepository
    @Autowired lateinit var postings: JobPostingRepository

    private val now: Instant = Instant.now().truncatedTo(ChronoUnit.MILLIS)
    private lateinit var linkedIn: JobSource
    private lateinit var other: JobSource

    @BeforeEach
    fun setUp() {
        linkedIn = sources.save(source("LinkedIn"))
        other = sources.save(source("Other board"))
    }

    // --- de-duplication -------------------------------------------------------------------

    @Test
    fun `exists check finds a posting already saved for the same source`() {
        postings.saveAndFlush(posting(linkedIn, "ext-1"))

        assertTrue(postings.existsBySourceIdAndExternalId(linkedIn.id!!, "ext-1"))
        assertFalse(postings.existsBySourceIdAndExternalId(linkedIn.id!!, "ext-2"))
        assertFalse(postings.existsBySourceIdAndExternalId(other.id!!, "ext-1"))
    }

    @Test
    fun `saving the same source and external id twice fails on the unique constraint`() {
        postings.saveAndFlush(posting(linkedIn, "ext-1"))

        assertThrows<DataIntegrityViolationException> {
            postings.saveAndFlush(posting(linkedIn, "ext-1"))
        }
    }

    @Test
    fun `the same external id is allowed on different sources`() {
        postings.saveAndFlush(posting(linkedIn, "ext-1"))
        postings.saveAndFlush(posting(other, "ext-1"))

        assertEquals(2, postings.count())
    }

    // --- time window ----------------------------------------------------------------------

    @Test
    fun `findByDiscoveredAtAfter returns only postings discovered after the instant`() {
        postings.saveAll(
            listOf(
                posting(linkedIn, "10m", discoveredAt = now.minusSeconds(600)),
                posting(linkedIn, "5m-exact", discoveredAt = now.minusSeconds(300)),
                posting(linkedIn, "3m", discoveredAt = now.minusSeconds(180)),
                posting(linkedIn, "30s", discoveredAt = now.minusSeconds(30)),
            ),
        )

        val page = postings.findByDiscoveredAtAfter(
            now.minusSeconds(300),
            PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "discoveredAt")),
        )

        assertEquals(listOf("30s", "3m"), page.content.map { it.externalId })
        assertEquals(2, page.totalElements)
    }

    // --- filtered search ------------------------------------------------------------------

    @Test
    fun `search combines source, applied, time window and keyword filters`() {
        postings.saveAll(
            listOf(
                posting(linkedIn, "a", title = "Senior Kotlin Engineer", discoveredAt = now.minusSeconds(60)),
                posting(linkedIn, "b", title = "Java Developer", company = "Kotlin Corp", discoveredAt = now.minusSeconds(60)),
                posting(linkedIn, "c", title = "Kotlin Developer", discoveredAt = now.minusSeconds(60), applied = true),
                posting(linkedIn, "d", title = "Kotlin Lead", discoveredAt = now.minusSeconds(3600)),
                posting(other, "e", title = "Kotlin Developer", discoveredAt = now.minusSeconds(60)),
                posting(linkedIn, "f", title = "Python Developer", discoveredAt = now.minusSeconds(60)),
            ),
        )

        val result = postings.search(
            JobPostingFilter(
                sourceIds = listOf(linkedIn.id!!),
                applied = false,
                discoveredAfter = now.minusSeconds(600),
                keyword = "  KOTLIN ",
            ),
            PageRequest.of(0, 10, Sort.by("externalId")),
        )

        assertEquals(listOf("a", "b"), result.content.map { it.externalId })
    }

    @Test
    fun `an empty filter returns everything`() {
        postings.saveAll(listOf(posting(linkedIn, "a"), posting(other, "b", applied = true)))

        assertEquals(2, postings.search(JobPostingFilter(), PageRequest.of(0, 10)).totalElements)
    }

    @Test
    fun `keyword wildcards are matched literally`() {
        postings.saveAll(
            listOf(
                posting(linkedIn, "pct", title = "100% remote Kotlin"),
                posting(linkedIn, "plain", title = "Kotlin Developer"),
            ),
        )

        val result = postings.search(JobPostingFilter(keyword = "100%"), PageRequest.of(0, 10))

        assertEquals(listOf("pct"), result.content.map { it.externalId })
    }

    @Test
    fun `search results come with their source loaded`() {
        postings.saveAndFlush(posting(linkedIn, "a"))

        val first = postings.search(JobPostingFilter(), PageRequest.of(0, 10)).content.single()

        assertEquals("LinkedIn", first.source.name)
    }
}
