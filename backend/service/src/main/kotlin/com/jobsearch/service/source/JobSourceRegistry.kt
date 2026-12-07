package com.jobsearch.service.source

import com.jobsearch.repository.entity.SourceType
import org.springframework.stereotype.Component

/** Looks up the adapter for a source type. Every [JobSourceAdapter] bean is registered automatically. */
@Component
class JobSourceRegistry(adapters: List<JobSourceAdapter>) {

    private val byType: Map<SourceType, JobSourceAdapter>

    init {
        val duplicates = adapters.groupBy { it.type }.filterValues { it.size > 1 }
        require(duplicates.isEmpty()) {
            "More than one JobSourceAdapter for " + duplicates.entries.joinToString { (type, list) ->
                "$type: ${list.joinToString { it.javaClass.simpleName }}"
            }
        }
        byType = adapters.associateBy { it.type }
    }

    /** Source types that have an adapter in the running application. */
    val supportedTypes: Set<SourceType> get() = byType.keys

    fun find(type: SourceType): JobSourceAdapter? = byType[type]

    fun get(type: SourceType): JobSourceAdapter =
        find(type) ?: throw NoAdapterException(type)
}

class NoAdapterException(val type: SourceType) :
    IllegalStateException("No job source adapter is available for source type $type")
