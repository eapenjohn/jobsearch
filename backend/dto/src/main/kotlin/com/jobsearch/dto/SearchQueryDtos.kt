package com.jobsearch.dto

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import java.time.Instant

data class SearchQueryDto(
    val id: Long,
    val sourceId: Long,
    val keywords: String,
    val location: String?,
    val remote: Boolean,
    val enabled: Boolean,
    val createdAt: Instant,
)

data class CreateSearchQueryRequest(
    @field:NotBlank
    @field:Size(max = 255)
    val keywords: String? = null,

    @field:Size(max = 255)
    val location: String? = null,

    val remote: Boolean = false,

    val enabled: Boolean = true,
)
