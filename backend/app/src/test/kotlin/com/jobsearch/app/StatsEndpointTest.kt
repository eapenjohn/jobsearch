package com.jobsearch.app

import com.jobsearch.repository.JobPostingRepository
import com.jobsearch.repository.JobSourceRepository
import com.jobsearch.repository.entity.JobPosting
import com.jobsearch.repository.entity.JobSource
import com.jobsearch.repository.entity.SourceType
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.test.context.ActiveProfiles
import tools.jackson.databind.json.JsonMapper
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class StatsEndpointTest {

    @LocalServerPort private var port: Int = 0
    @Autowired lateinit var sources: JobSourceRepository
    @Autowired lateinit var postings: JobPostingRepository

    private fun get(path: String): HttpResponse<String> = HttpClient.newHttpClient().send(
        HttpRequest.newBuilder(URI("http://localhost:$port$path")).GET().header("Accept", "application/json").build(),
        HttpResponse.BodyHandlers.ofString(),
    )

    @Test
    fun `GET stats returns counts as JSON`() {
        // This context may be shared with other endpoint tests, so check this source's row and lower bounds.
        val source = sources.save(JobSource(name = "Stats endpoint", type = SourceType.FAKE))
        val now = Instant.now()
        postings.save(JobPosting(source = source, externalId = "s1", title = "One", url = "https://example.com/s1", discoveredAt = now))
        postings.save(JobPosting(source = source, externalId = "s2", title = "Two", url = "https://example.com/s2",
            discoveredAt = now, applied = true, appliedAt = now))

        val response = get("/api/stats")

        assertEquals(200, response.statusCode())
        assertTrue(response.headers().firstValue("Content-Type").orElse("").startsWith("application/json"))
        val json = JsonMapper.builder().build().readTree(response.body())
        assertTrue(json["newPostings"]["lastMinute"].asLong() >= 2)
        assertTrue(json["newPostings"]["last5Minutes"].asLong() >= 2)
        assertTrue(json["newPostings"]["last10Minutes"].asLong() >= 2)
        assertTrue(json["totalApplied"].asLong() >= 1)
        val row = json["sources"].first { it["sourceId"].asLong() == source.id }
        assertEquals("Stats endpoint", row["name"].asString())
        assertEquals("FAKE", row["type"].asString())
        assertEquals(2, row["totalPostings"].asLong())
        assertEquals(1, row["applied"].asLong())
    }
}
