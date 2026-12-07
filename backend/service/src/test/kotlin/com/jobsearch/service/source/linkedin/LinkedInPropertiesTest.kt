package com.jobsearch.service.source.linkedin

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.boot.context.properties.bind.BindException
import org.springframework.boot.context.properties.bind.Binder
import org.springframework.boot.context.properties.source.ConfigurationPropertySources
import org.springframework.core.env.MapPropertySource
import org.springframework.core.env.PropertySource
import org.springframework.core.env.SystemEnvironmentPropertySource
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LinkedInPropertiesTest {

    private val prefix = "jobsearch.sources.linkedin"
    private val goodUrl = "https://www.linkedin.com/jobs/search/?keywords=kotlin%20developer&location=Berlin&sortBy=DD"

    private fun bind(vararg sources: PropertySource<*>): LinkedInProperties =
        Binder(sources.flatMap { ConfigurationPropertySources.from(it) }.filterNotNull())
            .bindOrCreate(prefix, LinkedInProperties::class.java)

    private fun bind(values: Map<String, Any>) = bind(MapPropertySource("test", values.mapKeys { "$prefix.${it.key}" }))

    /** The binding fails with an IllegalArgumentException somewhere in its cause chain; returns its message. */
    private fun bindError(values: Map<String, Any>): String {
        val e = assertThrows<BindException> { bind(values) }
        return generateSequence<Throwable>(e) { it.cause }.filterIsInstance<IllegalArgumentException>().first().message!!
    }

    @Test
    fun `defaults are safe when nothing is configured`() {
        val p = bind(emptyMap())
        assertFalse(p.enabled)
        assertEquals(Duration.ofMinutes(10), p.pollInterval)
        assertEquals(Duration.ofSeconds(5), p.pauseBetweenSearches)
        assertEquals(10, p.maxSearches)
        assertTrue(p.searches.isEmpty())
    }

    @Test
    fun `binds kebab-case settings and searches`() {
        val p = bind(
            mapOf(
                "enabled" to "true",
                "poll-interval" to "PT15M",
                "pause-between-searches" to "PT2S",
                "max-searches" to "3",
                "searches[0].name" to "kotlin-berlin",
                "searches[0].url" to goodUrl,
                "searches[1].name" to "remote-backend",
                "searches[1].url" to "https://www.linkedin.com/jobs/search?keywords=backend&f_WT=2",
            ),
        )
        assertTrue(p.enabled)
        assertEquals(Duration.ofMinutes(15), p.pollInterval)
        assertEquals(Duration.ofSeconds(2), p.pauseBetweenSearches)
        assertEquals(3, p.maxSearches)
        assertEquals(listOf("kotlin-berlin", "remote-backend"), p.searches.map { it.name })
        assertEquals(goodUrl, p.searches[0].url)
    }

    @Test
    fun `environment variables override the settings file`() {
        val file = MapPropertySource(
            "linkedin.yml",
            mapOf("$prefix.poll-interval" to "PT10M", "$prefix.searches[0].name" to "from-file", "$prefix.searches[0].url" to goodUrl),
        )
        val env = SystemEnvironmentPropertySource(
            "systemEnvironment",
            mapOf(
                "JOBSEARCH_SOURCES_LINKEDIN_ENABLED" to "true",
                "JOBSEARCH_SOURCES_LINKEDIN_POLLINTERVAL" to "PT15M",
                "JOBSEARCH_SOURCES_LINKEDIN_SEARCHES_0_NAME" to "kotlin-env",
                "JOBSEARCH_SOURCES_LINKEDIN_SEARCHES_0_URL" to "https://www.linkedin.com/jobs/search/?keywords=kotlin",
            ),
        )

        val p = bind(env, file) // first source wins, as in Spring's environment

        assertTrue(p.enabled)
        assertEquals(Duration.ofMinutes(15), p.pollInterval)
        assertEquals(listOf("kotlin-env"), p.searches.map { it.name })
        assertEquals("https://www.linkedin.com/jobs/search/?keywords=kotlin", p.searches.single().url)
    }

    @Test
    fun `a poll interval below five minutes is raised to five minutes`() {
        assertEquals(Duration.ofMinutes(5), bind(mapOf("poll-interval" to "PT1M")).pollInterval)
        assertEquals(Duration.ofMinutes(5), bind(mapOf("poll-interval" to "PT5M")).pollInterval)
        assertEquals(Duration.ofMinutes(6), bind(mapOf("poll-interval" to "PT6M")).pollInterval)
    }

    @Test
    fun `accepts the newer search-results URLs`() {
        listOf(
            "https://www.linkedin.com/jobs/search-results/?keywords=java&geoId=90009496&f_TPR=r10000",
            "https://www.linkedin.com/jobs/search-results?keywords=java",
            "https://www.linkedin.com/jobs/search-results",
        ).forEach { url -> assertTrue(LinkedInProperties.isLinkedInJobSearchUrl(url), url) }
        assertFalse(LinkedInProperties.isLinkedInJobSearchUrl("https://www.linkedin.com/jobs/search-resultsx"))
    }

    @Test
    fun `nested browser settings belong to another class and are ignored`() {
        val p = bind(mapOf("browser.headless" to "true", "browser.profile-dir" to "./data/browser/linkedin"))
        assertFalse(p.enabled)
    }

    @Test
    fun `an invalid url stops binding with a message naming the entry`() {
        listOf(
            "http://www.linkedin.com/jobs/search/?keywords=kotlin",
            "https://linkedin.com/jobs/search/?keywords=kotlin",
            "https://www.linkedin.com/jobs/view/123/",
            "https://www.linkedin.com/jobs/searchy",
            "https://www.linkedin.com.evil.example/jobs/search/",
            "https://user@www.linkedin.com/jobs/search/",
            "https://www.linkedin.com/jobs/search/?keywords=a b",
            "https://www.linkedin.com/jobs/search/?keywords=" + "x".repeat(2048),
        ).forEach { url ->
            val message = bindError(
                mapOf("searches[0].name" to "good", "searches[0].url" to goodUrl, "searches[1].name" to "bad-one", "searches[1].url" to url),
            )
            assertTrue(message.startsWith("$prefix.searches[1] (name 'bad-one'): url"), "for $url: $message")
        }
    }

    @Test
    fun `a duplicate name stops binding with a message naming both entries`() {
        val message = bindError(
            mapOf(
                "searches[0].name" to "kotlin", "searches[0].url" to goodUrl,
                "searches[1].name" to "kotlin", "searches[1].url" to goodUrl,
            ),
        )
        assertEquals("$prefix.searches[1] (name 'kotlin'): duplicate name, already used by $prefix.searches[0]", message)
    }

    @Test
    fun `invalid or missing names are rejected`() {
        assertTrue(bindError(mapOf("searches[0].url" to goodUrl)).contains("searches[0]: name is required"))
        assertTrue(bindError(mapOf("searches[0].name" to "Kotlin Berlin", "searches[0].url" to goodUrl)).contains("lower-case letters"))
        assertTrue(bindError(mapOf("searches[0].name" to "a".repeat(101), "searches[0].url" to goodUrl)).contains("at most 100"))
        assertTrue(bindError(mapOf("searches[0].name" to "kotlin")).contains("searches[0] (name 'kotlin'): url is required"))
    }

    @Test
    fun `only the first max-searches searches are used`() {
        val values = (0 until 4).flatMap { i ->
            listOf("searches[$i].name" to "s$i", "searches[$i].url" to goodUrl)
        }.toMap() + ("max-searches" to "2")
        val p = bind(values)
        assertEquals(listOf("s0", "s1"), p.activeSearches.map { it.name })
        assertEquals(listOf("s2", "s3"), p.ignoredSearches.map { it.name })
    }

    @Test
    fun `other settings are validated`() {
        assertTrue(bindError(mapOf("max-searches" to "0")).contains("max-searches must be at least 1"))
        assertTrue(bindError(mapOf("pause-between-searches" to "-PT1S")).contains("pause-between-searches must not be negative"))
    }
}
