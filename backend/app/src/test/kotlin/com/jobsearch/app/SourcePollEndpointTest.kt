package com.jobsearch.app

import com.jobsearch.repository.JobSourceRepository
import com.jobsearch.repository.SearchQueryRepository
import com.jobsearch.repository.entity.JobSource
import com.jobsearch.repository.entity.SearchQuery
import com.jobsearch.repository.entity.SourceStatus
import com.jobsearch.repository.entity.SourceType
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.test.context.ActiveProfiles
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlin.test.assertContains
import kotlin.test.assertEquals

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class SourcePollEndpointTest {

    @LocalServerPort private var port: Int = 0
    @Autowired lateinit var sources: JobSourceRepository
    @Autowired lateinit var queries: SearchQueryRepository

    private fun post(path: String): HttpResponse<String> = HttpClient.newHttpClient().send(
        HttpRequest.newBuilder(URI("http://localhost:$port$path"))
            .POST(HttpRequest.BodyPublishers.noBody())
            .header("Accept", "application/json")
            .build(),
        HttpResponse.BodyHandlers.ofString(),
    )

    @Test
    fun `POST poll returns the poll result`() {
        val source = sources.save(JobSource(name = "Endpoint demo", type = SourceType.FAKE))
        queries.save(SearchQuery(source = source, keywords = "kotlin"))

        val response = post("/api/sources/${source.id}/poll")

        assertEquals(200, response.statusCode())
        assertContains(response.body(), "\"sourceId\":${source.id}")
        assertContains(response.body(), "\"queries\":1")
        assertContains(response.body(), "\"failedQueries\":0")
    }

    @Test
    fun `unknown source gives 404`() {
        assertEquals(404, post("/api/sources/987654/poll").statusCode())
    }

    @Test
    fun `disabled source gives 409`() {
        val off = sources.save(JobSource(name = "Endpoint off", type = SourceType.FAKE, enabled = false))
        assertEquals(409, post("/api/sources/${off.id}/poll").statusCode())
    }

    @Test
    fun `paused source gives 409`() {
        val paused = sources.save(
            JobSource(name = "Endpoint paused", type = SourceType.FAKE, status = SourceStatus.NEEDS_LOGIN, statusReason = "login page"),
        )
        queries.save(SearchQuery(source = paused, keywords = "kotlin"))
        assertEquals(409, post("/api/sources/${paused.id}/poll").statusCode())
    }
}
