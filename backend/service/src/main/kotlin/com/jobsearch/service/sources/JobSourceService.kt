package com.jobsearch.service.sources

import com.jobsearch.dto.CreateJobSourceRequest
import com.jobsearch.dto.JobSourceDto
import com.jobsearch.dto.UpdateJobSourceRequest
import com.jobsearch.repository.JobPostingRepository
import com.jobsearch.repository.JobSourceRepository
import com.jobsearch.repository.entity.JobSource
import com.jobsearch.service.ConflictException
import com.jobsearch.service.NotFoundException
import com.jobsearch.service.mapping.applyTo
import com.jobsearch.service.mapping.toDto
import com.jobsearch.service.mapping.toEntity
import com.jobsearch.service.source.linkedin.ManagedSourceGuard
import org.springframework.data.domain.Sort
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** Create, read, update and delete job sources. Requests are validated by the controller before they get here. */
@Service
class JobSourceService(
    private val sources: JobSourceRepository,
    private val postings: JobPostingRepository,
) {
    @Transactional(readOnly = true)
    fun list(): List<JobSourceDto> = sources.findAll(Sort.by("id")).map { it.toDto() }

    @Transactional(readOnly = true)
    fun get(id: Long): JobSourceDto = find(id).toDto()

    @Transactional
    fun create(request: CreateJobSourceRequest): JobSourceDto {
        val entity = request.toEntity()
        ManagedSourceGuard.requireNotManaged(entity.type) // LinkedIn comes from linkedin.yml
        requireUniqueName(entity.name)
        return sources.save(entity).toDto()
    }

    @Transactional
    fun update(id: Long, request: UpdateJobSourceRequest): JobSourceDto {
        val source = find(id)
        ManagedSourceGuard.requireEditable(source)
        request.name?.trim()?.let { if (it != source.name) requireUniqueName(it) }
        return request.applyTo(source).let { sources.save(it) }.toDto()
    }

    /** Deletes a source and its search queries. Refused when postings exist, so applied history is never lost. */
    @Transactional
    fun delete(id: Long) {
        val source = find(id)
        ManagedSourceGuard.requireEditable(source)
        if (postings.existsBySourceId(id)) {
            throw ConflictException(
                "SOURCE_HAS_POSTINGS",
                "Source '${source.name}' has job postings and cannot be deleted; disable it instead",
            )
        }
        sources.delete(source) // search_query rows go with it (ON DELETE CASCADE)
    }

    internal fun find(id: Long): JobSource = sources.findById(id).orElseThrow { NotFoundException("Job source", id) }

    private fun requireUniqueName(name: String) {
        if (sources.existsByName(name)) {
            throw ConflictException("DUPLICATE_NAME", "A job source named '$name' already exists")
        }
    }
}
