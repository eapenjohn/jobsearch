package com.jobsearch.service.polling

/** Outcome of polling one search query. */
data class QueryPollResult(
    val queryId: Long,
    val sourceId: Long,
    val fetched: Int,
    val saved: Int,
    val error: String? = null,
) {
    val failed: Boolean get() = error != null
}

/** Outcome of polling several queries (a scheduler tick or a manual poll of one source). */
data class PollSummary(val queries: List<QueryPollResult>, val durationMillis: Long) {
    val fetched: Int get() = queries.sumOf { it.fetched }
    val saved: Int get() = queries.sumOf { it.saved }
    val failedQueries: Int get() = queries.count { it.failed }
}

class SourceNotFoundException(val sourceId: Long) : RuntimeException("Job source $sourceId does not exist")

/** The source exists but cannot be polled right now (disabled, paused, or no adapter for its type). */
class SourceNotPollableException(val sourceId: Long, reason: String) :
    RuntimeException("Job source $sourceId cannot be polled: $reason")
