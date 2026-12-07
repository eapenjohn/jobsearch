package com.jobsearch.dto

/** Result of DELETE /api/dev/demo-data (dev profile only). */
data class DemoDataClearedDto(
    val sources: Int,
    val queries: Int,
    val postings: Int,
    /** Backup taken before deleting, as a path inside the data folder; null when nothing was deleted or the database is in memory. */
    val backupFile: String?,
)
