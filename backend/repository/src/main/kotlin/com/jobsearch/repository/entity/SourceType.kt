package com.jobsearch.repository.entity

/** Kind of job source. Each value has a matching adapter in the service module (#6). */
enum class SourceType {
    LINKEDIN,

    /** Generated demo postings; the adapter only exists in the dev and test profiles. */
    FAKE,
}
