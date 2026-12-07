package com.jobsearch.service.source

import com.jobsearch.repository.entity.SearchQuery
import com.jobsearch.repository.entity.SourceType
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class JobSourceRegistryTest {

    private class StubAdapter(override val type: SourceType) : JobSourceAdapter {
        override fun fetch(query: SearchQuery, since: Instant?) = emptyList<FetchedJob>()
    }

    @Test
    fun `adapters are registered by their type`() {
        val linkedIn = StubAdapter(SourceType.LINKEDIN)
        val fake = StubAdapter(SourceType.FAKE)

        val registry = JobSourceRegistry(listOf(linkedIn, fake))

        assertSame(linkedIn, registry.get(SourceType.LINKEDIN))
        assertSame(fake, registry.get(SourceType.FAKE))
        assertEquals(setOf(SourceType.LINKEDIN, SourceType.FAKE), registry.supportedTypes)
    }

    @Test
    fun `a type without an adapter is reported clearly`() {
        val registry = JobSourceRegistry(listOf(StubAdapter(SourceType.FAKE)))

        assertNull(registry.find(SourceType.LINKEDIN))
        val e = assertThrows<NoAdapterException> { registry.get(SourceType.LINKEDIN) }
        assertEquals(SourceType.LINKEDIN, e.type)
    }

    @Test
    fun `two adapters for the same type are rejected at startup`() {
        val e = assertThrows<IllegalArgumentException> {
            JobSourceRegistry(listOf(StubAdapter(SourceType.FAKE), StubAdapter(SourceType.FAKE)))
        }
        assertTrue(e.message!!.contains("FAKE"))
    }
}
