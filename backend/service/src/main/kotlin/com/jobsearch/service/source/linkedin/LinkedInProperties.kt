package com.jobsearch.service.source.linkedin

import org.slf4j.LoggerFactory
import org.springframework.boot.context.properties.ConfigurationProperties
import java.net.URI
import java.net.URISyntaxException
import java.time.Duration

/**
 * LinkedIn source settings from `linkedin.yml` (ADR 001, "Settings"). Validated when bound, so a bad
 * entry stops startup with a message that names it. Synced into the database by [LinkedInSettingsSync].
 *
 * Browser settings under `jobsearch.sources.linkedin.browser` are bound by a separate class (#33);
 * unknown nested keys are ignored here.
 */
@ConfigurationProperties(LinkedInProperties.PREFIX)
class LinkedInProperties(
    /** Turn on after signing in once with the linkedin-login command (#33). */
    val enabled: Boolean = false,
    /** How often every search runs. Values below [MIN_POLL_INTERVAL] are raised to it, with a warning. */
    pollInterval: Duration = Duration.ofMinutes(10),
    /** Gap between two searches within one poll; searches never run in parallel. */
    val pauseBetweenSearches: Duration = Duration.ofSeconds(5),
    /** Searches beyond this many are ignored, with a warning. */
    val maxSearches: Int = 10,
    /** The LinkedIn job searches to run, each a URL copied from LinkedIn's job search. */
    val searches: List<Search> = emptyList(),
) {
    /** One configured search. [name] is its stable key in the database; [url] is opened as-is. */
    data class Search(val name: String? = null, val url: String? = null)

    /** The effective poll interval: the configured one, raised to at least [MIN_POLL_INTERVAL]. */
    val pollInterval: Duration = if (pollInterval < MIN_POLL_INTERVAL) {
        log.warn("{}.poll-interval {} is below the minimum {}; using {}", PREFIX, pollInterval, MIN_POLL_INTERVAL, MIN_POLL_INTERVAL)
        MIN_POLL_INTERVAL
    } else {
        pollInterval
    }

    init {
        require(!pauseBetweenSearches.isNegative) { "$PREFIX.pause-between-searches must not be negative, got $pauseBetweenSearches" }
        require(maxSearches >= 1) { "$PREFIX.max-searches must be at least 1, got $maxSearches" }
        val seen = mutableMapOf<String, Int>()
        searches.forEachIndexed { i, search ->
            val entry = "$PREFIX.searches[$i]" + (search.name?.let { " (name '$it')" } ?: "")
            val name = search.name
            require(!name.isNullOrBlank()) { "$entry: name is required" }
            require(name.length <= MAX_NAME_LENGTH) { "$entry: name must be at most $MAX_NAME_LENGTH characters" }
            require(NAME_PATTERN.matches(name)) { "$entry: name may only contain lower-case letters, digits and '-'" }
            seen.put(name, i)?.let { first ->
                throw IllegalArgumentException("$entry: duplicate name, already used by $PREFIX.searches[$first]")
            }
            val url = search.url
            require(!url.isNullOrBlank()) { "$entry: url is required" }
            require(url.length <= MAX_URL_LENGTH) { "$entry: url must be at most $MAX_URL_LENGTH characters" }
            require(isLinkedInJobSearchUrl(url)) { "$entry: url must be a LinkedIn job search URL starting with $URL_PREFIX, got '$url'" }
        }
    }

    /** The searches to sync: the first [maxSearches]. */
    val activeSearches: List<Search> get() = searches.take(maxSearches)

    /** Searches beyond [maxSearches], which are ignored. */
    val ignoredSearches: List<Search> get() = searches.drop(maxSearches)

    companion object {
        const val PREFIX = "jobsearch.sources.linkedin"
        val MIN_POLL_INTERVAL: Duration = Duration.ofMinutes(5)
        const val MAX_NAME_LENGTH = 100
        const val MAX_URL_LENGTH = 2048
        const val URL_PREFIX = "https://www.linkedin.com/jobs/search"
        private val NAME_PATTERN = Regex("[a-z0-9-]+")
        private val log = LoggerFactory.getLogger(LinkedInProperties::class.java)

        /** Job search pages LinkedIn serves: `/jobs/search` and the newer `/jobs/search-results`. */
        private val SEARCH_PATHS = listOf("/jobs/search", "/jobs/search-results")

        /**
         * `https://www.linkedin.com/jobs/search[-results]`, optionally with a trailing `/`, more path
         * and a query string, with no port or user info.
         */
        fun isLinkedInJobSearchUrl(url: String): Boolean {
            val uri = try {
                URI(url)
            } catch (e: URISyntaxException) {
                return false
            }
            val path = uri.rawPath ?: return false
            return uri.scheme == "https" &&
                uri.rawAuthority == "www.linkedin.com" &&
                SEARCH_PATHS.any { path == it || path.startsWith("$it/") }
        }
    }
}
