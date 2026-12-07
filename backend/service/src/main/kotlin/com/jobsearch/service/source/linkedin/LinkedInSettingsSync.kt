package com.jobsearch.service.source.linkedin

import com.jobsearch.repository.JobSourceRepository
import com.jobsearch.repository.SearchQueryRepository
import com.jobsearch.repository.entity.JobSource
import com.jobsearch.repository.entity.SearchQuery
import com.jobsearch.repository.entity.SourceType
import org.slf4j.LoggerFactory
import org.springframework.boot.ApplicationArguments
import org.springframework.boot.ApplicationRunner
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.stereotype.Component
import org.springframework.transaction.support.TransactionTemplate

/** What one sync changed. [searches] is the number of searches now configured (after `max-searches`). */
data class LinkedInSyncResult(
    val sourceId: Long,
    val enabled: Boolean,
    val pollIntervalSeconds: Int,
    val searches: Int,
    val created: Int,
    val updated: Int,
    val disabled: Int,
)

/**
 * Syncs `linkedin.yml` into the database once at startup, in one transaction (ADR 001, "Settings"):
 * - the single `LINKEDIN` job source, named "LinkedIn", gets `enabled` and `poll_interval_seconds` from the settings
 * - each configured search is upserted as a search query keyed by `config_key = name`
 * - stored LinkedIn queries that are no longer configured are disabled, never deleted, so their postings keep their link
 *
 * The settings file is the source of truth: see [ManagedSourceGuard] for keeping the API from changing these rows.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class LinkedInSettingsSync(
    private val properties: LinkedInProperties,
    private val sources: JobSourceRepository,
    private val queries: SearchQueryRepository,
    private val transactions: TransactionTemplate,
) : ApplicationRunner {

    private val log = LoggerFactory.getLogger(javaClass)

    override fun run(args: ApplicationArguments) {
        sync()
    }

    fun sync(): LinkedInSyncResult = requireNotNull(transactions.execute { syncInTransaction() })

    private fun syncInTransaction(): LinkedInSyncResult {
        val ignored = properties.ignoredSearches
        if (ignored.isNotEmpty()) {
            log.warn(
                "LinkedIn settings: only the first {} searches are used (max-searches); ignoring {}",
                properties.maxSearches, ignored.joinToString { it.name.orEmpty() },
            )
        }

        val source = upsertSource()
        val sourceId = requireNotNull(source.id)
        val stored = queries.findAllBySourceId(sourceId)
        val byKey = stored.filter { it.configKey != null }.associateBy { it.configKey }

        var created = 0
        var updated = 0
        val configured = properties.activeSearches
        for (search in configured) {
            val name = requireNotNull(search.name)
            val url = requireNotNull(search.url)
            val existing = byKey[name]
            if (existing == null) {
                queries.save(SearchQuery(source = source, keywords = name, enabled = true, searchUrl = url, configKey = name))
                created++
            } else if (existing.searchUrl != url || existing.keywords != name || !existing.enabled) {
                existing.searchUrl = url
                existing.keywords = name
                existing.enabled = true
                updated++
            }
        }

        val configuredNames = configured.mapNotNull { it.name }.toSet()
        var disabled = 0
        for (query in stored) {
            if (query.enabled && query.configKey !in configuredNames) {
                query.enabled = false
                disabled++
            }
        }

        val result = LinkedInSyncResult(
            sourceId = sourceId,
            enabled = source.enabled,
            pollIntervalSeconds = source.pollIntervalSeconds,
            searches = configured.size,
            created = created,
            updated = updated,
            disabled = disabled,
        )
        log.info(
            "LinkedIn settings: enabled={}, interval={}, {} searches ({} new, {} updated, {} disabled)",
            properties.enabled, properties.pollInterval, configured.size, created, updated, disabled,
        )
        return result
    }

    /** Finds the LinkedIn source (preferring one already named [SOURCE_NAME]) or creates it, then applies the settings. */
    private fun upsertSource(): JobSource {
        val linkedInSources = sources.findAllByType(SourceType.LINKEDIN).sortedBy { it.id }
        val source = linkedInSources.firstOrNull { it.name == SOURCE_NAME } ?: linkedInSources.firstOrNull()
        if (linkedInSources.size > 1) {
            log.warn(
                "LinkedIn settings: {} LINKEDIN sources exist; syncing source {} '{}' only",
                linkedInSources.size, source?.id, source?.name,
            )
        }
        val pollIntervalSeconds = Math.toIntExact(properties.pollInterval.seconds)
        if (source == null) {
            checkNameFree()
            return sources.save(
                JobSource(name = SOURCE_NAME, type = SourceType.LINKEDIN, enabled = properties.enabled, pollIntervalSeconds = pollIntervalSeconds),
            )
        }
        if (source.name != SOURCE_NAME) {
            checkNameFree()
            source.name = SOURCE_NAME
        }
        source.enabled = properties.enabled
        source.pollIntervalSeconds = pollIntervalSeconds
        return source
    }

    private fun checkNameFree() {
        val clash = sources.findByName(SOURCE_NAME) ?: return
        throw IllegalStateException(
            "Cannot sync LinkedIn settings: job source ${clash.id} is already named '$SOURCE_NAME' but has type ${clash.type}. " +
                "Rename that source and restart.",
        )
    }

    companion object {
        const val SOURCE_NAME = "LinkedIn"
    }
}
