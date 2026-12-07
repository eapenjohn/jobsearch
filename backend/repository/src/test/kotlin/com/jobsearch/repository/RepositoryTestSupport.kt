package com.jobsearch.repository

import com.jobsearch.repository.entity.JobPosting
import com.jobsearch.repository.entity.JobSource
import com.jobsearch.repository.entity.SourceType
import java.time.Instant

fun source(name: String = "LinkedIn", enabled: Boolean = true) =
    JobSource(name = name, type = SourceType.LINKEDIN, enabled = enabled)

fun posting(
    source: JobSource,
    externalId: String,
    title: String = "Kotlin Developer",
    company: String? = "Acme",
    discoveredAt: Instant = Instant.now(),
    applied: Boolean = false,
) = JobPosting(
    source = source,
    externalId = externalId,
    title = title,
    url = "https://example.com/jobs/$externalId",
    company = company,
    discoveredAt = discoveredAt,
    applied = applied,
)
