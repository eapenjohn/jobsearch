package com.jobsearch.service.source.linkedin

import com.jobsearch.repository.entity.JobSource
import com.jobsearch.repository.entity.SearchQuery
import com.jobsearch.repository.entity.SourceType
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.junit.jupiter.api.assertThrows
import kotlin.test.assertEquals

class ManagedSourceGuardTest {

    private val linkedIn = JobSource(name = "LinkedIn", type = SourceType.LINKEDIN, id = 1)
    private val fake = JobSource(name = "Demo", type = SourceType.FAKE, id = 2)

    @Test
    fun `the LinkedIn source and its queries are managed in linkedin yml`() {
        val e = assertThrows<ManagedBySettingsException> { ManagedSourceGuard.requireEditable(linkedIn) }
        assertEquals("managed in linkedin.yml", e.message)
        assertEquals(SourceType.LINKEDIN, e.type)

        assertThrows<ManagedBySettingsException> { ManagedSourceGuard.requireEditable(SearchQuery(source = linkedIn, keywords = "x")) }
        assertThrows<ManagedBySettingsException> { ManagedSourceGuard.requireNotManaged(SourceType.LINKEDIN) }
    }

    @Test
    fun `other sources and their queries can be edited`() {
        assertDoesNotThrow { ManagedSourceGuard.requireEditable(fake) }
        assertDoesNotThrow { ManagedSourceGuard.requireEditable(SearchQuery(source = fake, keywords = "x")) }
        assertDoesNotThrow { ManagedSourceGuard.requireNotManaged(SourceType.FAKE) }
    }
}
