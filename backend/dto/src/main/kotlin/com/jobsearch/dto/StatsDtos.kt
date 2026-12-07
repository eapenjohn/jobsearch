package com.jobsearch.dto

/** Result of GET /api/stats. */
data class StatsDto(
    /** Postings discovered in the last 1, 5 and 10 minutes (strictly after now minus the window). */
    val newPostings: NewPostingsDto,
    /** All postings currently marked as applied. */
    val totalApplied: Long,
    /** One entry per configured source, including sources without postings, ordered by id. */
    val sources: List<SourceStatsDto>,
)

data class NewPostingsDto(
    val lastMinute: Long,
    val last5Minutes: Long,
    val last10Minutes: Long,
)

data class SourceStatsDto(
    val sourceId: Long,
    val name: String,
    val type: JobSourceType,
    val totalPostings: Long,
    val applied: Long,
)
