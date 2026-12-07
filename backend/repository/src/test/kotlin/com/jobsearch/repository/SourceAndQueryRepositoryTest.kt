package com.jobsearch.repository

import com.jobsearch.repository.entity.SearchQuery
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest
import kotlin.test.assertEquals

@DataJpaTest(properties = ["spring.jpa.hibernate.ddl-auto=validate"])
class SourceAndQueryRepositoryTest {

    @Autowired lateinit var sources: JobSourceRepository
    @Autowired lateinit var queries: SearchQueryRepository

    @Test
    fun `findAllByEnabledTrue skips disabled sources`() {
        sources.saveAll(listOf(source("On"), source("Off", enabled = false)))

        assertEquals(listOf("On"), sources.findAllByEnabledTrue().map { it.name })
    }

    @Test
    fun `only enabled queries on enabled sources are returned for polling`() {
        val on = sources.save(source("On"))
        val off = sources.save(source("Off", enabled = false))
        queries.saveAll(
            listOf(
                SearchQuery(source = on, keywords = "kotlin"),
                SearchQuery(source = on, keywords = "paused", enabled = false),
                SearchQuery(source = off, keywords = "source off"),
            ),
        )

        val due = queries.findAllByEnabledTrueAndSourceEnabledTrue()

        assertEquals(listOf("kotlin"), due.map { it.keywords })
        assertEquals("On", due.single().source.name)
    }
}
