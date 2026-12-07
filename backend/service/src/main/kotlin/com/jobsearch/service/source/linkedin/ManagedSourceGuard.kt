package com.jobsearch.service.source.linkedin

import com.jobsearch.repository.entity.JobSource
import com.jobsearch.repository.entity.SearchQuery
import com.jobsearch.repository.entity.SourceType

/**
 * A source or query is managed by a settings file and can't be changed through the API.
 * The controller layer's error handler (#11) maps it to HTTP 409.
 */
class ManagedBySettingsException(val type: SourceType, message: String) : RuntimeException(message)

/**
 * LinkedIn's source and queries are synced from `linkedin.yml` at startup (ADR 001, "Settings"), so the settings
 * file is their source of truth. Services behind the source and query endpoints (#11) call these checks before
 * creating, changing or deleting a source or query.
 */
object ManagedSourceGuard {

    /** Source types whose source and queries come from a settings file. */
    val MANAGED_TYPES: Set<SourceType> = setOf(SourceType.LINKEDIN)

    fun isManaged(type: SourceType): Boolean = type in MANAGED_TYPES

    /** Throws if [type] is managed in a settings file, e.g. when creating a source of that type. */
    fun requireNotManaged(type: SourceType) {
        if (isManaged(type)) throw ManagedBySettingsException(type, message(type))
    }

    /** Throws if [source] (or its queries) may not be changed through the API. */
    fun requireEditable(source: JobSource) = requireNotManaged(source.type)

    /** Throws if [query] belongs to a source that is managed in a settings file. */
    fun requireEditable(query: SearchQuery) = requireNotManaged(query.source.type)

    private fun message(type: SourceType) = when (type) {
        SourceType.LINKEDIN -> "managed in linkedin.yml"
        else -> "managed in the settings file"
    }
}
