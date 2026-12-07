package com.jobsearch.app

import com.jobsearch.repository.JobPostingRepository
import com.jobsearch.repository.JobSourceRepository
import com.jobsearch.repository.SearchQueryRepository
import com.jobsearch.repository.entity.JobPosting
import com.jobsearch.repository.entity.JobSource
import com.jobsearch.repository.entity.SearchQuery
import com.jobsearch.repository.entity.SourceType
import com.jobsearch.service.dev.DemoDataService
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.builder.SpringApplicationBuilder
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.delete
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DemoDataTest {

    /** Leaves the shared test database empty for other test classes. */
    private fun clean(sources: JobSourceRepository, queries: SearchQueryRepository, postings: JobPostingRepository) {
        postings.deleteAll(); queries.deleteAll(); sources.deleteAll()
    }

    /** Seeds one FAKE source (query, 3 postings, one applied) and one LINKEDIN source with a posting. */
    private fun seed(sources: JobSourceRepository, queries: SearchQueryRepository, postings: JobPostingRepository): JobSource {
        postings.deleteAll(); queries.deleteAll(); sources.deleteAll()
        val demo = sources.save(JobSource(name = "Demo source", type = SourceType.FAKE))
        val q = queries.save(SearchQuery(source = demo, keywords = "kotlin"))
        repeat(3) { i ->
            postings.save(JobPosting(source = demo, searchQuery = q, externalId = "fake-$i", title = "Demo $i",
                url = "https://example.com/$i", applied = i == 0))
        }
        val real = sources.save(JobSource(name = "Real source (demo-data test)", type = SourceType.LINKEDIN))
        queries.save(SearchQuery(source = real, keywords = "backend"))
        postings.save(JobPosting(source = real, externalId = "li-1", title = "Real job", url = "https://example.com/li-1"))
        return real
    }

    @Nested
    @SpringBootTest
    @ActiveProfiles("test")
    inner class Service {
        @Autowired lateinit var service: DemoDataService
        @Autowired lateinit var sources: JobSourceRepository
        @Autowired lateinit var queries: SearchQueryRepository
        @Autowired lateinit var postings: JobPostingRepository

        @BeforeEach
        fun setUp() {
            seed(sources, queries, postings)
        }

        @AfterEach
        fun tearDown() = clean(sources, queries, postings)

        @Test
        fun `deletes only FAKE sources with their queries and postings`() {
            val result = service.clearDemoData()

            assertEquals(1, result.sources)
            assertEquals(1, result.queries)
            assertEquals(3, result.postings, "applied demo postings are deleted too")
            assertNull(result.backupFile, "in-memory test database is not backed up")
            assertEquals(listOf("Real source (demo-data test)"), sources.findAll().map { it.name })
            assertEquals(listOf("backend"), queries.findAll().map { it.keywords })
            assertEquals(listOf("li-1"), postings.findAll().map { it.externalId })
        }

        @Test
        fun `a second call deletes nothing and still succeeds`() {
            service.clearDemoData()
            val again = service.clearDemoData()
            assertEquals(Triple(0, 0, 0), Triple(again.sources, again.queries, again.postings))
            assertEquals(1, postings.count())
        }
    }

    @Nested
    @SpringBootTest
    @AutoConfigureMockMvc
    @ActiveProfiles("dev", "test")
    inner class EndpointInDev {
        @Autowired lateinit var mvc: MockMvc
        @Autowired lateinit var sources: JobSourceRepository
        @Autowired lateinit var queries: SearchQueryRepository
        @Autowired lateinit var postings: JobPostingRepository

        @Test
        fun `DELETE demo-data returns the counts`() {
            seed(sources, queries, postings)
            mvc.delete("/api/dev/demo-data").andExpect {
                status { isOk() }
                jsonPath("$.sources") { value(1) }
                jsonPath("$.queries") { value(1) }
                jsonPath("$.postings") { value(3) }
            }
            mvc.delete("/api/dev/demo-data").andExpect { jsonPath("$.postings") { value(0) } }
        }

        @AfterEach
        fun tearDown() = clean(sources, queries, postings)
    }

    @Nested
    @SpringBootTest
    @AutoConfigureMockMvc
    @ActiveProfiles("test")
    inner class EndpointOutsideDev {
        @Autowired lateinit var mvc: MockMvc

        @Test
        fun `the endpoint does not exist outside the dev profile`() {
            mvc.delete("/api/dev/demo-data").andExpect {
                status { isNotFound() }
                jsonPath("$.code") { value("NOT_FOUND") }
            }
        }
    }

    @TempDir
    lateinit var dataDir: Path

    @Test
    fun `a file database is backed up before demo data is deleted`() {
        SpringApplicationBuilder(JobSearchApplication::class.java).run(
            "--jobsearch.data-dir=${dataDir.toAbsolutePath().invariantSeparatorsPathString}",
            "--server.port=0",
            "--jobsearch.polling.enabled=false",
        ).use { ctx ->
            seed(ctx.getBean(JobSourceRepository::class.java), ctx.getBean(SearchQueryRepository::class.java),
                ctx.getBean(JobPostingRepository::class.java))

            val result = ctx.getBean(DemoDataService::class.java).clearDemoData()

            val backup = dataDir.resolve(result.backupFile!!)
            assertTrue(result.backupFile!!.startsWith("backups/jobsearch-before-clear-demo-"), result.backupFile)
            assertTrue(Files.size(backup) > 0, "backup zip exists and is not empty")
            assertEquals(3, result.postings)
        }
    }
}
