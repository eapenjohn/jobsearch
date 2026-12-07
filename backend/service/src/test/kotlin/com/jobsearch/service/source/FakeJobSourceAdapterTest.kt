package com.jobsearch.service.source

import com.jobsearch.repository.entity.JobSource
import com.jobsearch.repository.entity.SearchQuery
import com.jobsearch.repository.entity.SourceType
import com.jobsearch.service.source.fake.FakeJobSourceAdapter
import com.jobsearch.service.source.fake.FakeSourceProperties
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class FakeJobSourceAdapterTest {

    private val source = JobSource(name = "Demo", type = SourceType.FAKE, id = 1)
    private val query = SearchQuery(source = source, keywords = "kotlin", remote = true, id = 5)
    private val t0 = Instant.parse("2026-12-07T10:00:10Z")

    private fun adapterAt(instant: Instant, jobs: Int = 3) =
        FakeJobSourceAdapter(FakeSourceProperties(jobsPerBucket = jobs), Clock.fixed(instant, ZoneOffset.UTC))

    @Test
    fun `returns the configured number of postings with stable unique ids`() {
        val jobs = adapterAt(t0).fetch(query, null)

        assertEquals(3, jobs.size)
        assertEquals(3, jobs.map { it.externalId }.toSet().size)
        jobs.forEach {
            assertTrue(it.externalId.startsWith("fake-5-"))
            assertTrue(it.title.startsWith("Kotlin "), it.title)
            assertEquals("Remote", it.location)
            assertTrue(it.url.endsWith(it.externalId))
        }
    }

    @Test
    fun `polls within the same minute return the same postings`() {
        val first = adapterAt(t0).fetch(query, null)
        val again = adapterAt(t0.plusSeconds(40)).fetch(query, t0)

        assertEquals(first, again)
    }

    @Test
    fun `the next minute brings new postings`() {
        val first = adapterAt(t0).fetch(query, null).map { it.externalId }.toSet()
        val next = adapterAt(t0.plus(Duration.ofMinutes(1))).fetch(query, t0).map { it.externalId }.toSet()

        assertTrue(first.intersect(next).isEmpty())
    }

    @Test
    fun `different queries get different postings`() {
        val other = SearchQuery(source = source, keywords = "kotlin", id = 6)

        assertNotEquals(adapterAt(t0).fetch(query, null), adapterAt(t0).fetch(other, null))
    }

    @Test
    fun `posted time is never after the current minute`() {
        val bucketStart = Instant.parse("2026-12-07T10:00:00Z")
        adapterAt(t0, jobs = 20).fetch(query, null).forEach {
            assertTrue(!it.postedAt!!.isAfter(bucketStart), "${it.postedAt}")
        }
    }

    @Test
    fun `invalid settings are rejected`() {
        assertThrows<IllegalArgumentException> { FakeSourceProperties(jobsPerBucket = -1) }
        assertThrows<IllegalArgumentException> { FakeSourceProperties(bucket = Duration.ZERO) }
    }
}
