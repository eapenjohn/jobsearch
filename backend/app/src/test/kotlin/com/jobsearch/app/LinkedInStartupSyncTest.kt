package com.jobsearch.app

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.boot.builder.SpringApplicationBuilder
import org.springframework.context.ConfigurableApplicationContext
import org.springframework.core.env.StandardEnvironment
import org.springframework.core.env.SystemEnvironmentPropertySource
import org.springframework.jdbc.core.JdbcTemplate
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Starts the whole app (test profile, ddl-auto=validate) against one in-memory database that outlives each
 * start, so a restart with changed settings can be checked like a real one.
 */
class LinkedInStartupSyncTest {

    private val dbUrl = "jdbc:h2:mem:linkedin-sync-${UUID.randomUUID()};DB_CLOSE_DELAY=-1"
    private val kotlinUrl = "https://www.linkedin.com/jobs/search/?keywords=kotlin&sortBy=DD"
    private val javaUrl = "https://www.linkedin.com/jobs/search/?keywords=java&sortBy=DD"

    /** Starts the app with [env] as environment variables (highest precedence) and [args] as command-line args. */
    private fun start(env: Map<String, Any> = emptyMap(), vararg args: String): ConfigurableApplicationContext {
        val environment = StandardEnvironment()
        // The "-systemEnvironment" suffix makes Spring map names like POLLINTERVAL as it does for real env vars.
        environment.propertySources.addFirst(SystemEnvironmentPropertySource("test-systemEnvironment", env))
        return SpringApplicationBuilder(JobSearchApplication::class.java)
            .environment(environment)
            .profiles("test")
            .run("--spring.datasource.url=$dbUrl", "--server.port=0", *args)
    }

    private fun ConfigurableApplicationContext.rows(sql: String) =
        getBean(JdbcTemplate::class.java).queryForList(sql).map { row -> row.mapKeys { it.key.lowercase() } }

    private fun ConfigurableApplicationContext.linkedInSource() =
        rows("SELECT name, enabled, poll_interval_seconds FROM job_source WHERE type = 'LINKEDIN'")

    private fun ConfigurableApplicationContext.linkedInQueries() =
        rows(
            "SELECT q.config_key, q.keywords, q.search_url, q.enabled FROM search_query q " +
                "JOIN job_source s ON s.id = q.source_id WHERE s.type = 'LINKEDIN' ORDER BY q.config_key",
        )

    @Test
    fun `with the shipped settings startup creates only the disabled LinkedIn source`() {
        start().use { ctx ->
            assertEquals(listOf(mapOf("name" to "LinkedIn", "enabled" to false, "poll_interval_seconds" to 600)), ctx.linkedInSource())
            assertTrue(ctx.linkedInQueries().isEmpty())
        }
    }

    @Test
    fun `environment variables configure the source and searches, and a restart applies changed settings`() {
        start(
            mapOf(
                "JOBSEARCH_SOURCES_LINKEDIN_ENABLED" to "true",
                "JOBSEARCH_SOURCES_LINKEDIN_POLLINTERVAL" to "PT15M",
                "JOBSEARCH_SOURCES_LINKEDIN_SEARCHES_0_NAME" to "kotlin",
                "JOBSEARCH_SOURCES_LINKEDIN_SEARCHES_0_URL" to kotlinUrl,
                "JOBSEARCH_SOURCES_LINKEDIN_SEARCHES_1_NAME" to "java",
                "JOBSEARCH_SOURCES_LINKEDIN_SEARCHES_1_URL" to javaUrl,
            ),
        ).use { ctx ->
            assertEquals(listOf(mapOf("name" to "LinkedIn", "enabled" to true, "poll_interval_seconds" to 900)), ctx.linkedInSource())
            assertEquals(
                listOf(
                    mapOf("config_key" to "java", "keywords" to "java", "search_url" to javaUrl, "enabled" to true),
                    mapOf("config_key" to "kotlin", "keywords" to "kotlin", "search_url" to kotlinUrl, "enabled" to true),
                ),
                ctx.linkedInQueries(),
            )
        }

        // Restart: interval below the minimum, "java" removed.
        start(
            emptyMap(),
            "--jobsearch.sources.linkedin.poll-interval=PT1M",
            "--jobsearch.sources.linkedin.searches[0].name=kotlin",
            "--jobsearch.sources.linkedin.searches[0].url=$kotlinUrl",
        ).use { ctx ->
            assertEquals(listOf(mapOf("name" to "LinkedIn", "enabled" to false, "poll_interval_seconds" to 300)), ctx.linkedInSource())
            assertEquals(listOf(false, true), ctx.linkedInQueries().map { it["enabled"] }, "java is disabled, kotlin stays")
        }
    }

    @Test
    fun `an invalid url stops startup with a message naming the entry`() {
        val e = assertThrows<Exception> {
            start(
                emptyMap(),
                "--jobsearch.sources.linkedin.searches[0].name=jobs-view",
                "--jobsearch.sources.linkedin.searches[0].url=https://www.linkedin.com/jobs/view/123/",
            ).close()
        }
        val messages = generateSequence<Throwable>(e) { it.cause }.mapNotNull { it.message }.joinToString(" | ")
        assertTrue(
            "jobsearch.sources.linkedin.searches[0] (name 'jobs-view'): url must be a LinkedIn job search URL" in messages,
            messages,
        )
    }

    @Test
    fun `a duplicate name stops startup with a message naming the entry`() {
        val e = assertThrows<Exception> {
            start(
                emptyMap(),
                "--jobsearch.sources.linkedin.searches[0].name=kotlin",
                "--jobsearch.sources.linkedin.searches[0].url=$kotlinUrl",
                "--jobsearch.sources.linkedin.searches[1].name=kotlin",
                "--jobsearch.sources.linkedin.searches[1].url=$javaUrl",
            ).close()
        }
        val messages = generateSequence<Throwable>(e) { it.cause }.mapNotNull { it.message }.joinToString(" | ")
        assertTrue("jobsearch.sources.linkedin.searches[1] (name 'kotlin'): duplicate name" in messages, messages)
    }
}
