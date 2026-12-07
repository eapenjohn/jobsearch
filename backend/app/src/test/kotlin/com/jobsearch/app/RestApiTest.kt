package com.jobsearch.app

import com.jobsearch.controller.ApiExceptionHandler
import com.jobsearch.repository.JobPostingRepository
import com.jobsearch.repository.JobSourceRepository
import com.jobsearch.repository.SearchQueryRepository
import com.jobsearch.repository.entity.JobPosting
import com.jobsearch.repository.entity.JobSource
import com.jobsearch.repository.entity.SearchQuery
import com.jobsearch.repository.entity.SourceType
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.hasItems
import org.hamcrest.Matchers.matchesPattern
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.ResultActionsDsl
import org.springframework.test.web.servlet.delete
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.options
import org.springframework.test.web.servlet.patch
import org.springframework.test.web.servlet.post
import org.springframework.test.web.servlet.put
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** Every REST endpoint through Spring MVC, against the real schema; each test rolls back. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class RestApiTest {

    @Autowired lateinit var mvc: MockMvc
    @Autowired lateinit var sources: JobSourceRepository
    @Autowired lateinit var queries: SearchQueryRepository
    @Autowired lateinit var postings: JobPostingRepository

    private lateinit var demo: JobSource
    private lateinit var recent: JobPosting
    private lateinit var old: JobPosting

    @BeforeEach
    fun seed() {
        demo = sources.save(JobSource(name = "API demo", type = SourceType.FAKE))
        val query = queries.save(SearchQuery(source = demo, keywords = "kotlin"))
        val now = Instant.now()
        recent = postings.save(JobPosting(source = demo, searchQuery = query, externalId = "recent", title = "Kotlin Developer",
            url = "https://example.com/recent", company = "Acme", discoveredAt = now.minusSeconds(30)))
        old = postings.save(JobPosting(source = demo, searchQuery = query, externalId = "old", title = "Java Engineer",
            url = "https://example.com/old", company = "Globex", discoveredAt = now.minusSeconds(3 * 3600)))
    }

    private fun ResultActionsDsl.errorBody(status: HttpStatus, code: String) = andExpect {
        status { isEqualTo(status.value()) }
        content { contentTypeCompatibleWith(MediaType.APPLICATION_JSON) }
        jsonPath("$.code") { value(code) }
        jsonPath("$.message") { isString() }
    }

    // --- jobs ---------------------------------------------------------------------------------

    @Test
    fun `GET jobs filters by time window and returns a page`() {
        mvc.get("/api/jobs") { param("since", "10m"); param("sourceId", demo.id.toString()) }.andExpect {
            status { isOk() }
            jsonPath("$.items.length()") { value(1) }
            jsonPath("$.items[0].title") { value("Kotlin Developer") }
            jsonPath("$.items[0].source.name") { value("API demo") }
            jsonPath("$.items[0].discoveredAt") { value(matchesPattern("""\d{4}-\d\d-\d\dT.*Z""")) }
            jsonPath("$.total") { value(1) }
            jsonPath("$.page") { value(0) }
            jsonPath("$.size") { value(20) }
        }
        mvc.get("/api/jobs") { param("sourceId", demo.id.toString()); param("q", "java") }.andExpect {
            jsonPath("$.items[0].title") { value("Java Engineer") }
        }
    }

    @Test
    fun `GET jobs rejects invalid parameters with field errors`() {
        mvc.get("/api/jobs") { param("since", "5 minutes") }.errorBody(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED")
            .andExpect { jsonPath("$.fieldErrors[0].field") { value("since") } }
        mvc.get("/api/jobs") { param("sourceId", "abc") }.errorBody(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED")
            .andExpect { jsonPath("$.fieldErrors[0].field") { value("sourceId") } }
        mvc.get("/api/jobs") { param("size", "0") }.errorBody(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED")
            .andExpect { jsonPath("$.fieldErrors[0].field") { value("size") } }
        mvc.get("/api/jobs") { param("page", "-1") }.errorBody(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED")
            .andExpect { jsonPath("$.fieldErrors[0].field") { value("page") } }
    }

    @Test
    fun `GET job by id, and 404 for an unknown id`() {
        mvc.get("/api/jobs/${recent.id}").andExpect {
            status { isOk() }
            jsonPath("$.id") { value(recent.id!!.toInt()) }
            jsonPath("$.applied") { value(false) }
        }
        mvc.get("/api/jobs/987654").errorBody(HttpStatus.NOT_FOUND, "NOT_FOUND")
    }

    @Test
    fun `PATCH applied marks and unmarks, and applications lists it`() {
        mvc.patch("/api/jobs/${recent.id}/applied") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"applied": true, "notes": "via referral"}"""
        }.andExpect {
            status { isOk() }
            jsonPath("$.applied") { value(true) }
            jsonPath("$.appliedAt") { isString() }
            jsonPath("$.notes") { value("via referral") }
        }
        mvc.get("/api/applications").andExpect {
            status { isOk() }
            jsonPath("$.items[0].id") { value(recent.id!!.toInt()) }
            jsonPath("$.total") { value(1) }
        }
        mvc.patch("/api/jobs/${recent.id}/applied") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"applied": false}"""
        }.andExpect {
            jsonPath("$.applied") { value(false) }
            jsonPath("$.appliedAt") { doesNotExist() }
        }
        mvc.get("/api/applications").andExpect { jsonPath("$.total") { value(0) } }
    }

    @Test
    fun `PATCH applied validates its body`() {
        mvc.patch("/api/jobs/${recent.id}/applied") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"notes": "${"n".repeat(4001)}"}"""
        }.errorBody(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED").andExpect {
            jsonPath("$.fieldErrors[*].field") { value(hasItems("applied", "notes")) }
        }
        mvc.patch("/api/jobs/${recent.id}/applied") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"applied": """
        }.errorBody(HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST")
        mvc.patch("/api/jobs/987654/applied") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"applied": true}"""
        }.errorBody(HttpStatus.NOT_FOUND, "NOT_FOUND")
    }

    @Test
    fun `GET stats`() {
        mvc.get("/api/stats").andExpect {
            status { isOk() }
            jsonPath("$.newPostings") { exists() }
        }
    }

    // --- sources and queries ------------------------------------------------------------------

    @Test
    fun `source CRUD`() {
        val location = mvc.post("/api/sources") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"name": "  Board  ", "type": "FAKE", "pollIntervalSeconds": 120}"""
        }.andExpect {
            status { isCreated() }
            header { string("Location", containsString("/api/sources/")) }
            jsonPath("$.name") { value("Board") }
            jsonPath("$.pollIntervalSeconds") { value(120) }
        }.andReturn().response.getHeader("Location")!!
        val id = location.substringAfterLast('/')

        mvc.get("/api/sources").andExpect { jsonPath("$[*].name") { value(hasItems("API demo", "Board")) } }
        mvc.get("/api/sources/$id").andExpect { jsonPath("$.type") { value("FAKE") } }
        mvc.put("/api/sources/$id") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"enabled": false}"""
        }.andExpect {
            status { isOk() }
            jsonPath("$.enabled") { value(false) }
            jsonPath("$.name") { value("Board") }
        }
        mvc.delete("/api/sources/$id").andExpect { status { isNoContent() } }
        mvc.get("/api/sources/$id").errorBody(HttpStatus.NOT_FOUND, "NOT_FOUND")
    }

    @Test
    fun `creating a source returns field errors for invalid input`() {
        mvc.post("/api/sources") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"name": " ", "pollIntervalSeconds": 5}"""
        }.errorBody(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED").andExpect {
            jsonPath("$.fieldErrors[*].field") { value(hasItems("name", "type", "pollIntervalSeconds")) }
        }
        mvc.post("/api/sources") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"name": "x", "type": "MYSPACE"}"""
        }.errorBody(HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST").andExpect {
            jsonPath("$.fieldErrors[0].field") { value("type") }
        }
        mvc.post("/api/sources") {
            contentType = MediaType.TEXT_PLAIN
            content = "name=x"
        }.errorBody(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE")
    }

    @Test
    fun `duplicate names and deleting a source with postings are conflicts`() {
        mvc.post("/api/sources") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"name": "API demo", "type": "FAKE"}"""
        }.errorBody(HttpStatus.CONFLICT, "DUPLICATE_NAME")
        mvc.delete("/api/sources/${demo.id}").errorBody(HttpStatus.CONFLICT, "SOURCE_HAS_POSTINGS")
    }

    @Test
    fun `search queries of a source`() {
        val created = mvc.post("/api/sources/${demo.id}/queries") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"keywords": "backend", "location": "Berlin", "remote": true}"""
        }.andExpect {
            status { isCreated() }
            jsonPath("$.sourceId") { value(demo.id!!.toInt()) }
            jsonPath("$.remote") { value(true) }
        }.andReturn().response.contentAsString
        val queryId = Regex(""""id":(\d+)""").find(created)!!.groupValues[1]

        mvc.get("/api/sources/${demo.id}/queries").andExpect {
            jsonPath("$[*].keywords") { value(hasItems("kotlin", "backend")) }
        }
        mvc.post("/api/sources/${demo.id}/queries") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"keywords": ""}"""
        }.errorBody(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED").andExpect {
            jsonPath("$.fieldErrors[0].field") { value("keywords") }
        }

        val other = sources.save(JobSource(name = "Other", type = SourceType.FAKE))
        mvc.delete("/api/sources/${other.id}/queries/$queryId").errorBody(HttpStatus.NOT_FOUND, "NOT_FOUND")
        mvc.delete("/api/sources/${demo.id}/queries/$queryId").andExpect { status { isNoContent() } }
        mvc.get("/api/sources/987654/queries").errorBody(HttpStatus.NOT_FOUND, "NOT_FOUND")
    }

    @Test
    fun `poll endpoint uses the common error format`() {
        mvc.post("/api/sources/${demo.id}/poll").andExpect {
            status { isOk() }
            jsonPath("$.queries") { value(1) }
        }
        mvc.post("/api/sources/987654/poll").errorBody(HttpStatus.NOT_FOUND, "NOT_FOUND")
        val off = sources.save(JobSource(name = "Off", type = SourceType.FAKE, enabled = false))
        mvc.post("/api/sources/${off.id}/poll").errorBody(HttpStatus.CONFLICT, "SOURCE_NOT_POLLABLE")
    }

    // --- general ------------------------------------------------------------------------------

    @Test
    fun `unknown API paths and wrong methods return the error format`() {
        mvc.get("/api/nope").errorBody(HttpStatus.NOT_FOUND, "NOT_FOUND")
        mvc.delete("/api/jobs").errorBody(HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED")
    }

    @Test
    fun `unexpected errors give 500 without internals`() {
        val response = ApiExceptionHandler().unexpected(IllegalStateException("secret detail at com.jobsearch.Foo"))

        assertEquals(500, response.statusCode.value())
        assertEquals("INTERNAL_ERROR", response.body!!.code)
        assertEquals("An unexpected error occurred", response.body!!.message)
        assertFalse(response.body.toString().contains("secret"))
    }

    @Test
    fun `OpenAPI lists every endpoint and Swagger UI is served`() {
        mvc.get("/v3/api-docs").andExpect {
            status { isOk() }
            jsonPath("$.info.title") { value("Job Tracker API") }
            listOf(
                "/api/jobs", "/api/jobs/{id}", "/api/jobs/{id}/applied", "/api/applications", "/api/stats",
                "/api/sources", "/api/sources/{id}", "/api/sources/{id}/queries", "/api/sources/{id}/queries/{queryId}",
                "/api/sources/{id}/poll",
            ).forEach { path -> jsonPath("$.paths['$path']") { exists() } }
            jsonPath("$.paths['/actuator/health']") { doesNotExist() }
        }
        mvc.get("/swagger-ui.html").andExpect { status { is3xxRedirection() } }
        mvc.get("/swagger-ui/index.html").andExpect {
            status { isOk() }
            content { string(containsString("swagger-ui")) }
        }
    }

    @Nested
    @SpringBootTest
    @AutoConfigureMockMvc
    @ActiveProfiles("dev", "test")
    inner class CorsInDevProfile {
        @Autowired lateinit var devMvc: MockMvc

        @Test
        fun `the Vite dev server origin is allowed`() {
            devMvc.options("/api/jobs") {
                header("Origin", "http://localhost:5173")
                header("Access-Control-Request-Method", "GET")
            }.andExpect {
                status { isOk() }
                header { string("Access-Control-Allow-Origin", "http://localhost:5173") }
            }
            devMvc.options("/api/jobs") {
                header("Origin", "http://evil.example")
                header("Access-Control-Request-Method", "GET")
            }.andExpect { status { isForbidden() } }
        }
    }

    @Test
    fun `no CORS outside the dev profile`() {
        mvc.get("/api/stats") { header("Origin", "http://localhost:5173") }.andExpect {
            header { doesNotExist("Access-Control-Allow-Origin") }
        }
    }
}
