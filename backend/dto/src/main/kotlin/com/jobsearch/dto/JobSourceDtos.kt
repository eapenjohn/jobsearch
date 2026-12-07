package com.jobsearch.dto

import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size
import java.time.Instant

/** Kind of job source, as exposed by the API. Mirrors the repository's SourceType by name. */
enum class JobSourceType {
    LINKEDIN,

    /** Generated demo postings (dev and test profiles only). */
    FAKE,
}

const val MIN_POLL_INTERVAL_SECONDS = 10L
const val MAX_POLL_INTERVAL_SECONDS = 86_400L

/** Compact reference to a source, embedded in other DTOs. */
data class JobSourceRefDto(
    val id: Long,
    val name: String,
    val type: JobSourceType,
)

data class JobSourceDto(
    val id: Long,
    val name: String,
    val type: JobSourceType,
    val enabled: Boolean,
    val pollIntervalSeconds: Int,
    val createdAt: Instant,
    /** Only ACTIVE sources are polled; the others wait for you (sign in again, or wait out a checkpoint). */
    val status: JobSourceStatus,
    /** Why the source was paused; null while ACTIVE. */
    val statusReason: String?,
    /** When [status] last changed; null if it never has. */
    val statusChangedAt: Instant?,
)

/** Polling status of a source, as exposed by the API. Mirrors the repository's SourceStatus by name. */
enum class JobSourceStatus {
    ACTIVE,

    /** The source showed a login page. */
    NEEDS_LOGIN,

    /** The source showed a security checkpoint or CAPTCHA. */
    PAUSED_CHECKPOINT,
}

/**
 * Required fields are nullable so a missing value produces a field-level validation error
 * instead of a JSON parse error; they are guaranteed non-null once validation passes.
 */
data class CreateJobSourceRequest(
    @field:NotBlank
    @field:Size(max = 100)
    val name: String? = null,

    @field:NotNull
    val type: JobSourceType? = null,

    val enabled: Boolean = true,

    @field:Min(MIN_POLL_INTERVAL_SECONDS)
    @field:Max(MAX_POLL_INTERVAL_SECONDS)
    val pollIntervalSeconds: Int = 60,
)

/** Partial update: only non-null fields are changed. The source type cannot be changed. */
data class UpdateJobSourceRequest(
    @field:Size(min = 1, max = 100)
    @field:Pattern(regexp = ".*\\S.*", message = "must not be blank")
    val name: String? = null,

    val enabled: Boolean? = null,

    @field:Min(MIN_POLL_INTERVAL_SECONDS)
    @field:Max(MAX_POLL_INTERVAL_SECONDS)
    val pollIntervalSeconds: Int? = null,
)
