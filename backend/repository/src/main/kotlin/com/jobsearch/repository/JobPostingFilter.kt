package com.jobsearch.repository

import java.time.Instant

/** Criteria for listing job postings. A null or empty field means "don't filter on it". */
data class JobPostingFilter(
    val sourceIds: Collection<Long>? = null,
    val applied: Boolean? = null,
    /** Only postings discovered strictly after this instant. */
    val discoveredAfter: Instant? = null,
    /** Case-insensitive substring match on title or company. */
    val keyword: String? = null,
)
