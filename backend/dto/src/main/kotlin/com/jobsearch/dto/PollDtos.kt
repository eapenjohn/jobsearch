package com.jobsearch.dto

/** Result of POST /api/sources/{id}/poll. */
data class PollResultDto(
    val sourceId: Long,
    val queries: Int,
    val fetched: Int,
    val saved: Int,
    val failedQueries: Int,
    val durationMillis: Long,
    val errors: List<String> = emptyList(),
)
