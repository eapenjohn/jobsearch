package com.jobsearch.service.source.fake

import com.jobsearch.repository.entity.SearchQuery
import com.jobsearch.repository.entity.SourceType
import com.jobsearch.service.source.FetchedJob
import com.jobsearch.service.source.JobSourceAdapter
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.context.annotation.Profile
import org.springframework.stereotype.Component
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.random.Random

@ConfigurationProperties("jobsearch.sources.fake")
data class FakeSourceProperties(
    /** New postings generated per query per [bucket]. */
    val jobsPerBucket: Int = 3,
    /** Polls within the same bucket return the same postings, like a real listing page. */
    val bucket: Duration = Duration.ofMinutes(1),
    /** A query with exactly these keywords makes fetch() throw, to try out error handling. Blank disables it. */
    val failOnKeywords: String = "simulate-failure",
) {
    init {
        require(jobsPerBucket in 0..50) { "jobsearch.sources.fake.jobs-per-bucket must be 0..50" }
        require(!bucket.isNegative && !bucket.isZero) { "jobsearch.sources.fake.bucket must be positive" }
    }
}

/**
 * Generates plausible postings so the UI and poller can be exercised without a real source.
 * Deterministic: the same query in the same time bucket always yields the same postings,
 * and each new bucket yields new ones. Only active in the dev and test profiles.
 */
@Component
@Profile("dev", "test")
class FakeJobSourceAdapter(
    private val properties: FakeSourceProperties,
    private val clock: Clock,
) : JobSourceAdapter {

    override val type = SourceType.FAKE

    override fun fetch(query: SearchQuery, since: Instant?): List<FetchedJob> {
        if (properties.failOnKeywords.isNotBlank() && query.keywords.trim() == properties.failOnKeywords) {
            throw IllegalStateException("Simulated failure for query '${query.keywords}'")
        }
        val now = clock.instant()
        val bucketMillis = properties.bucket.toMillis()
        val bucket = now.toEpochMilli() / bucketMillis
        val bucketStart = Instant.ofEpochMilli(bucket * bucketMillis)
        val queryKey = query.id ?: query.keywords.hashCode().toLong()

        return (0 until properties.jobsPerBucket).map { i ->
            val random = Random(31 * (31 * queryKey + bucket) + i)
            val role = ROLES[random.nextInt(ROLES.size)]
            val externalId = "fake-$queryKey-$bucket-$i"
            FetchedJob(
                externalId = externalId,
                title = "${query.keywords.trim().replaceFirstChar { it.uppercase() }} $role",
                url = "https://example.com/jobs/$externalId",
                company = COMPANIES[random.nextInt(COMPANIES.size)],
                location = query.location ?: if (query.remote) "Remote" else LOCATIONS[random.nextInt(LOCATIONS.size)],
                description = "Generated posting for local development.",
                postedAt = bucketStart.minus(random.nextLong(0, 60), ChronoUnit.MINUTES),
            )
        }
    }

    private companion object {
        val ROLES = listOf("Developer", "Engineer", "Senior Engineer", "Lead", "Consultant", "Architect")
        val COMPANIES = listOf("Acme", "Globex", "Initech", "Umbrella", "Hooli", "Stark Industries", "Wayne Enterprises")
        val LOCATIONS = listOf("London", "Berlin", "Amsterdam", "Remote", "New York", "Toronto")
    }
}
