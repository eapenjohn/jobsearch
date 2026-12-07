package com.jobsearch.app

import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.test.context.ActiveProfiles
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlin.test.assertEquals

class H2ConsoleTest {

    private fun status(port: Int) = HttpClient.newHttpClient().send(
        HttpRequest.newBuilder(URI("http://localhost:$port/h2-console/")).GET().build(),
        HttpResponse.BodyHandlers.discarding(),
    ).statusCode()

    @Nested
    @SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
    @ActiveProfiles("test")
    inner class DefaultProfile {
        @LocalServerPort
        private var port: Int = 0

        @Test
        fun `console is disabled`() = assertEquals(404, status(port))
    }

    @Nested
    @SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
    @ActiveProfiles("dev", "test")
    inner class DevProfile {
        @LocalServerPort
        private var port: Int = 0

        @Test
        fun `console is enabled`() = assertEquals(200, status(port))
    }
}
