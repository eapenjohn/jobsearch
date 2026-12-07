package com.jobsearch.app

import com.jobsearch.repository.JobSourceRepository
import com.jobsearch.repository.SearchQueryRepository
import com.jobsearch.repository.entity.JobSource
import com.jobsearch.repository.entity.SearchQuery
import com.jobsearch.repository.entity.SourceType
import com.jobsearch.service.source.JobSourceRegistry
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.annotation.Transactional
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SourceAdapterWiringTest {

    @Nested
    @SpringBootTest
    @ActiveProfiles("dev", "test")
    @Transactional
    inner class DevProfile {
        @Autowired lateinit var registry: JobSourceRegistry
        @Autowired lateinit var sources: JobSourceRepository
        @Autowired lateinit var queries: SearchQueryRepository

        @Test
        fun `the fake adapter is registered and fetches for a stored query`() {
            assertTrue(SourceType.FAKE in registry.supportedTypes)

            val source = sources.save(JobSource(name = "Demo", type = SourceType.FAKE))
            val query = queries.save(SearchQuery(source = source, keywords = "kotlin"))

            val jobs = registry.get(source.type).fetch(query, null)

            assertEquals(3, jobs.size, "jobs-per-bucket from application-dev.yml")
        }
    }

    @Nested
    @SpringBootTest(properties = ["spring.datasource.url=jdbc:h2:mem:no-profile-\${random.uuid};DB_CLOSE_DELAY=-1"])
    inner class DefaultProfile {
        @Autowired lateinit var registry: JobSourceRegistry

        @Test
        fun `the fake adapter does not exist outside dev and test`() {
            assertFalse(SourceType.FAKE in registry.supportedTypes)
        }
    }
}
