package com.jobsearch.dto

import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Size
import java.time.Instant

data class JobPostingDto(
    val id: Long,
    val source: JobSourceRefDto,
    val title: String,
    val company: String?,
    val location: String?,
    val url: String,
    /** As reported by the source; often only accurate to the hour or day. */
    val postedAt: Instant?,
    /** When this app first saw the posting; drives the 1/5/10-minute filters. */
    val discoveredAt: Instant,
    val applied: Boolean,
    val appliedAt: Instant?,
    val notes: String?,
)

data class MarkAppliedRequest(
    @field:NotNull
    val applied: Boolean? = null,

    @field:Size(max = 4000)
    val notes: String? = null,
)
