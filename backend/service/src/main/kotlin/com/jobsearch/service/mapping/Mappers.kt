package com.jobsearch.service.mapping

import com.jobsearch.dto.CreateJobSourceRequest
import com.jobsearch.dto.CreateSearchQueryRequest
import com.jobsearch.dto.JobPostingDto
import com.jobsearch.dto.JobSourceDto
import com.jobsearch.dto.JobSourceRefDto
import com.jobsearch.dto.JobSourceStatus
import com.jobsearch.dto.JobSourceType
import com.jobsearch.dto.PageResponse
import com.jobsearch.dto.SearchQueryDto
import com.jobsearch.dto.UpdateJobSourceRequest
import com.jobsearch.repository.entity.JobPosting
import com.jobsearch.repository.entity.JobSource
import com.jobsearch.repository.entity.SearchQuery
import com.jobsearch.repository.entity.SourceStatus
import com.jobsearch.repository.entity.SourceType
import org.springframework.data.domain.Page

// Entity <-> DTO mapping. Lives in the service module so the dto module stays free of JPA.
// Request -> entity functions assume the request has already passed Bean Validation.

// --- enums --------------------------------------------------------------------------------

fun SourceType.toDto(): JobSourceType = JobSourceType.valueOf(name)

fun JobSourceType.toEntity(): SourceType = SourceType.valueOf(name)

fun SourceStatus.toDto(): JobSourceStatus = JobSourceStatus.valueOf(name)

// --- JobSource ----------------------------------------------------------------------------

fun JobSource.toDto() = JobSourceDto(
    id = persistedId(id, "JobSource"),
    name = name,
    type = type.toDto(),
    enabled = enabled,
    pollIntervalSeconds = pollIntervalSeconds,
    createdAt = createdAt,
    status = status.toDto(),
    statusReason = statusReason,
    statusChangedAt = statusChangedAt,
)

fun JobSource.toRefDto() = JobSourceRefDto(
    id = persistedId(id, "JobSource"),
    name = name,
    type = type.toDto(),
)

fun CreateJobSourceRequest.toEntity() = JobSource(
    name = requireValidated(name, "name").trim(),
    type = requireValidated(type, "type").toEntity(),
    enabled = enabled,
    pollIntervalSeconds = pollIntervalSeconds,
)

/** Applies only the fields present in the request. */
fun UpdateJobSourceRequest.applyTo(source: JobSource): JobSource = source.apply {
    this@applyTo.name?.let { name = it.trim() }
    this@applyTo.enabled?.let { enabled = it }
    this@applyTo.pollIntervalSeconds?.let { pollIntervalSeconds = it }
}

// --- SearchQuery --------------------------------------------------------------------------

fun SearchQuery.toDto() = SearchQueryDto(
    id = persistedId(id, "SearchQuery"),
    sourceId = persistedId(source.id, "JobSource"),
    keywords = keywords,
    location = location,
    remote = remote,
    enabled = enabled,
    createdAt = createdAt,
)

fun CreateSearchQueryRequest.toEntity(source: JobSource) = SearchQuery(
    source = source,
    keywords = requireValidated(keywords, "keywords").trim(),
    location = location?.trim()?.ifEmpty { null },
    remote = remote,
    enabled = enabled,
)

// --- JobPosting ---------------------------------------------------------------------------

fun JobPosting.toDto() = JobPostingDto(
    id = persistedId(id, "JobPosting"),
    source = source.toRefDto(),
    title = title,
    company = company,
    location = location,
    url = url,
    postedAt = postedAt,
    discoveredAt = discoveredAt,
    applied = applied,
    appliedAt = appliedAt,
    notes = notes,
)

// --- paging -------------------------------------------------------------------------------

fun <E : Any, D> Page<E>.toPageResponse(mapper: (E) -> D) = PageResponse(
    items = content.map(mapper),
    page = number,
    size = size,
    total = totalElements,
)

// --- helpers ------------------------------------------------------------------------------

private fun persistedId(id: Long?, entity: String): Long =
    requireNotNull(id) { "$entity has no id; save it before mapping to a DTO" }

private fun <T : Any> requireValidated(value: T?, field: String): T =
    requireNotNull(value) { "'$field' is required; validate the request before mapping it" }
