package com.jobsearch.service.source

import com.jobsearch.repository.entity.SearchQuery
import com.jobsearch.repository.entity.SourceType
import java.time.Instant

/**
 * One kind of job source (LinkedIn, a job board, ...). To add a source:
 * 1. add a [SourceType] value (and the matching API enum value),
 * 2. implement this interface as a Spring bean,
 * 3. put its settings under `jobsearch.sources.<type>` in application.yml (secrets from env vars).
 * The registry, poller and controllers pick it up without changes.
 */
interface JobSourceAdapter {
    val type: SourceType

    /**
     * Fetch current postings for [query]. [since] is the previous successful poll of this query
     * (null on the first poll); adapters may use it to narrow the request but don't have to.
     * Returning postings that were already seen is fine: the poller de-duplicates.
     */
    fun fetch(query: SearchQuery, since: Instant?): List<FetchedJob>
}

/** A posting as returned by a source, before it is stored. [externalId] must be stable per source. */
data class FetchedJob(
    val externalId: String,
    val title: String,
    val url: String,
    val company: String? = null,
    val location: String? = null,
    val description: String? = null,
    val postedAt: Instant? = null,
)
