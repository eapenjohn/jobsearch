package com.jobsearch.app

import com.jobsearch.repository.JobPostingFilter
import com.jobsearch.repository.JobPostingRepository
import com.jobsearch.repository.JobSourceRepository
import com.jobsearch.repository.entity.JobPosting
import com.jobsearch.repository.entity.JobSource
import com.jobsearch.repository.entity.SourceType
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.data.domain.PageRequest
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.annotation.Transactional
import kotlin.test.assertEquals

/** The full app (ddl-auto=validate) finds the repository module's entities and repositories. */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class RepositoryWiringTest {

    @Autowired lateinit var sources: JobSourceRepository
    @Autowired lateinit var postings: JobPostingRepository

    @Test
    fun `repositories are available and work against the Flyway schema`() {
        val source = sources.save(JobSource(name = "Wiring test", type = SourceType.LINKEDIN))
        postings.saveAndFlush(JobPosting(source = source, externalId = "1", title = "Dev", url = "https://example.com/1"))

        assertEquals(1, postings.search(JobPostingFilter(sourceIds = listOf(source.id!!)), PageRequest.of(0, 5)).totalElements)
    }
}
