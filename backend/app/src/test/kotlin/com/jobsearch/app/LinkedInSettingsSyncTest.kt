package com.jobsearch.app

import com.jobsearch.repository.JobPostingRepository
import com.jobsearch.repository.JobSourceRepository
import com.jobsearch.repository.SearchQueryRepository
import com.jobsearch.repository.entity.JobPosting
import com.jobsearch.repository.entity.JobSource
import com.jobsearch.repository.entity.SearchQuery
import com.jobsearch.repository.entity.SourceType
import com.jobsearch.service.source.linkedin.LinkedInProperties
import com.jobsearch.service.source.linkedin.LinkedInProperties.Search
import com.jobsearch.service.source.linkedin.LinkedInSettingsSync
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.support.TransactionTemplate
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** LinkedInSettingsSync against the real Flyway schema, run with different settings. */
@SpringBootTest
@ActiveProfiles("test")
class LinkedInSettingsSyncTest {

    @Autowired lateinit var sources: JobSourceRepository
    @Autowired lateinit var queries: SearchQueryRepository
    @Autowired lateinit var postings: JobPostingRepository
    @Autowired lateinit var transactions: TransactionTemplate

    private fun url(keywords: String) = "https://www.linkedin.com/jobs/search/?keywords=$keywords&sortBy=DD"

    private fun sync(enabled: Boolean = true, interval: Duration = Duration.ofMinutes(10), maxSearches: Int = 10, vararg searches: Pair<String, String>) =
        LinkedInSettingsSync(
            LinkedInProperties(enabled = enabled, pollInterval = interval, maxSearches = maxSearches, searches = searches.map { Search(it.first, it.second) }),
            sources, queries, transactions,
        ).sync()

    private fun linkedInSource() = sources.findAllByType(SourceType.LINKEDIN).sortedBy { it.id }.single()

    /** Stored LinkedIn queries as configKey -> (searchUrl, enabled). */
    private fun stored(): Map<String, Pair<String, Boolean>> = transactions.execute {
        queries.findAllBySourceId(linkedInSource().id!!).associate { it.configKey!! to (it.searchUrl!! to it.enabled) }
    }!!

    @BeforeEach
    fun clean() {
        postings.deleteAll()
        queries.deleteAll()
        sources.deleteAll()
    }

    @Test
    fun `creates the LinkedIn source and one query per search`() {
        val result = sync(enabled = true, interval = Duration.ofMinutes(15), searches = arrayOf("kotlin" to url("kotlin"), "java" to url("java")))

        val source = linkedInSource()
        assertEquals("LinkedIn", source.name)
        assertTrue(source.enabled)
        assertEquals(900, source.pollIntervalSeconds)
        assertEquals(mapOf("kotlin" to (url("kotlin") to true), "java" to (url("java") to true)), stored())
        assertEquals(listOf("java", "kotlin"), queries.findAllBySourceId(source.id!!).map { it.keywords }.sorted())
        assertEquals(Triple(2, 2, 0), Triple(result.searches, result.created, result.updated))
    }

    @Test
    fun `updates the source and changed queries, re-enables returning searches`() {
        sync(searches = arrayOf("kotlin" to url("kotlin"), "java" to url("java")))
        val sourceId = linkedInSource().id
        sync(searches = arrayOf("kotlin" to url("kotlin")))

        val result = sync(enabled = false, interval = Duration.ofMinutes(20), searches = arrayOf("kotlin" to url("kotlin-remote"), "java" to url("java")))

        val source = linkedInSource()
        assertEquals(sourceId, source.id, "the same source row is kept")
        assertFalse(source.enabled)
        assertEquals(1200, source.pollIntervalSeconds)
        assertEquals(mapOf("kotlin" to (url("kotlin-remote") to true), "java" to (url("java") to true)), stored())
        assertEquals(listOf(0, 2, 0), listOf(result.created, result.updated, result.disabled))
    }

    @Test
    fun `a removed search is disabled, not deleted, and its postings remain`() {
        sync(searches = arrayOf("kotlin" to url("kotlin"), "java" to url("java")))
        val java = queries.findAll().single { it.configKey == "java" }
        postings.save(
            JobPosting(source = linkedInSource(), searchQuery = java, externalId = "123", title = "Java Developer", url = "https://www.linkedin.com/jobs/view/123/"),
        )

        val result = sync(searches = arrayOf("kotlin" to url("kotlin")))

        assertEquals(1, result.disabled)
        assertEquals(mapOf("kotlin" to (url("kotlin") to true), "java" to (url("java") to false)), stored())
        val posting: Pair<Long?, String?>? = transactions.execute { postings.findAll().single().let { it.searchQuery?.id to it.searchQuery?.configKey } }
        assertEquals(java.id to "java", posting, "the posting still links to its query")
    }

    @Test
    fun `running twice with the same settings changes nothing`() {
        sync(searches = arrayOf("kotlin" to url("kotlin")))
        val before = stored()
        val queryIds = queries.findAll().map { it.id }

        val second = sync(searches = arrayOf("kotlin" to url("kotlin")))

        assertEquals(listOf(1, 0, 0, 0), listOf(second.searches, second.created, second.updated, second.disabled))
        assertEquals(before, stored())
        assertEquals(queryIds, queries.findAll().map { it.id })
        assertEquals(1, sources.count())
    }

    @Test
    fun `only the first max-searches searches are synced`() {
        val result = sync(maxSearches = 2, searches = arrayOf("a" to url("a"), "b" to url("b"), "c" to url("c")))

        assertEquals(2, result.searches)
        assertEquals(setOf("a", "b"), stored().keys)
    }

    @Test
    fun `queries not managed by the settings file are disabled and other sources are untouched`() {
        sync()
        val manual = queries.save(SearchQuery(source = linkedInSource(), keywords = "manual"))
        val demo = sources.save(JobSource(name = "Demo", type = SourceType.FAKE))
        val demoQuery = queries.save(SearchQuery(source = demo, keywords = "kotlin"))

        assertEquals(1, sync().disabled)

        assertFalse(queries.findById(manual.id!!).get().enabled)
        assertTrue(queries.findById(demoQuery.id!!).get().enabled)
        assertTrue(sources.findById(demo.id!!).get().enabled)
    }
}
