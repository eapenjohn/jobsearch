package com.jobsearch.repository

import com.jobsearch.repository.entity.SearchQuery
import com.jobsearch.repository.entity.SourceStatus
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager
import java.time.Instant
import kotlin.test.assertEquals

@DataJpaTest(properties = ["spring.jpa.hibernate.ddl-auto=validate"])
class SourceAndQueryRepositoryTest {

    @Autowired lateinit var sources: JobSourceRepository
    @Autowired lateinit var queries: SearchQueryRepository
    @Autowired lateinit var entities: TestEntityManager

    @Test
    fun `findAllByEnabledTrue skips disabled sources`() {
        sources.saveAll(listOf(source("On"), source("Off", enabled = false)))

        assertEquals(listOf("On"), sources.findAllByEnabledTrue().map { it.name })
    }

    @Test
    fun `only enabled queries on enabled, active sources are returned for polling`() {
        val on = sources.save(source("On"))
        val off = sources.save(source("Off", enabled = false))
        val needsLogin = sources.save(source("Needs login").apply { status = SourceStatus.NEEDS_LOGIN })
        val checkpoint = sources.save(source("Checkpoint").apply { status = SourceStatus.PAUSED_CHECKPOINT })
        queries.saveAll(
            listOf(
                SearchQuery(source = on, keywords = "kotlin"),
                SearchQuery(source = on, keywords = "paused", enabled = false),
                SearchQuery(source = off, keywords = "source off"),
                SearchQuery(source = needsLogin, keywords = "needs login"),
                SearchQuery(source = checkpoint, keywords = "checkpoint"),
            ),
        )

        val due = queries.findAllByEnabledTrueAndSourceEnabledTrueAndSourceStatus(SourceStatus.ACTIVE)

        assertEquals(listOf("kotlin"), due.map { it.keywords })
        assertEquals("On", due.single().source.name)
    }

    @Test
    fun `status columns round-trip and a new source starts ACTIVE`() {
        val changed = Instant.parse("2026-12-07T10:00:00Z")
        val saved = sources.saveAndFlush(source("New"))
        assertEquals(SourceStatus.ACTIVE, saved.status)

        saved.status = SourceStatus.PAUSED_CHECKPOINT
        saved.statusReason = "security check"
        saved.statusChangedAt = changed
        sources.saveAndFlush(saved)
        entities.clear()

        val reloaded = sources.findById(saved.id!!).get()
        assertEquals(SourceStatus.PAUSED_CHECKPOINT, reloaded.status)
        assertEquals("security check", reloaded.statusReason)
        assertEquals(changed, reloaded.statusChangedAt)
    }
}
