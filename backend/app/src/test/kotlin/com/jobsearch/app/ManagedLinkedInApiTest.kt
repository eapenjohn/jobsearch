package com.jobsearch.app

import com.jobsearch.repository.JobSourceRepository
import com.jobsearch.repository.SearchQueryRepository
import com.jobsearch.repository.entity.JobSource
import com.jobsearch.repository.entity.SearchQuery
import com.jobsearch.repository.entity.SourceType
import org.hamcrest.Matchers.containsString
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.MediaType
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.ResultActionsDsl
import org.springframework.test.web.servlet.delete
import org.springframework.test.web.servlet.post
import org.springframework.test.web.servlet.put
import org.springframework.transaction.annotation.Transactional

/** The LinkedIn source and its searches come from linkedin.yml, so the REST API refuses to change them. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ManagedLinkedInApiTest {

    @Autowired lateinit var mvc: MockMvc
    @Autowired lateinit var sources: JobSourceRepository
    @Autowired lateinit var queries: SearchQueryRepository

    private fun ResultActionsDsl.managed() = andExpect {
        status { isConflict() }
        jsonPath("$.code") { value("MANAGED_BY_SETTINGS") }
        jsonPath("$.message") { value(containsString("linkedin.yml")) }
    }

    @Test
    fun `creating a LinkedIn source is refused`() {
        mvc.post("/api/sources") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"name": "My LinkedIn", "type": "LINKEDIN"}"""
        }.managed()
    }

    @Test
    fun `the LinkedIn source and its searches cannot be changed`() {
        val linkedIn = sources.save(JobSource(name = "LinkedIn (api test)", type = SourceType.LINKEDIN))
        val query = queries.save(SearchQuery(source = linkedIn, keywords = "kotlin-berlin"))

        mvc.put("/api/sources/${linkedIn.id}") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"enabled": false}"""
        }.managed()
        mvc.delete("/api/sources/${linkedIn.id}").managed()
        mvc.post("/api/sources/${linkedIn.id}/queries") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"keywords": "backend"}"""
        }.managed()
        mvc.delete("/api/sources/${linkedIn.id}/queries/${query.id}").managed()
    }
}
