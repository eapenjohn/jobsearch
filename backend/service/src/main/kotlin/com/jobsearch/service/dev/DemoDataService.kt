package com.jobsearch.service.dev

import com.jobsearch.dto.DemoDataClearedDto
import com.jobsearch.repository.JobPostingRepository
import com.jobsearch.repository.JobSourceRepository
import com.jobsearch.repository.SearchQueryRepository
import com.jobsearch.repository.entity.SourceType
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionTemplate
import java.nio.file.Files
import java.nio.file.Path
import java.time.Clock
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * Removes demo data: every [SourceType.FAKE] source with its search queries and postings (applied or not).
 * Sources of other types and their postings are never touched. Before deleting anything, a file
 * database is backed up with H2's `BACKUP TO` (safe while the app is running).
 */
@Service
class DemoDataService(
    private val sources: JobSourceRepository,
    private val queries: SearchQueryRepository,
    private val postings: JobPostingRepository,
    private val transactions: TransactionTemplate,
    private val jdbc: JdbcTemplate,
    private val clock: Clock,
    @Value("\${jobsearch.data-dir}") private val dataDir: String,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    fun clearDemoData(): DemoDataClearedDto {
        val demoIds = sources.findAllByType(SourceType.FAKE).mapNotNull { it.id }
        if (demoIds.isEmpty()) return DemoDataClearedDto(sources = 0, queries = 0, postings = 0, backupFile = null)

        val backup = backup()
        val result = transactions.execute {
            val deletedPostings = postings.deleteAllBySourceIds(demoIds) // first: postings reference queries and sources
            val deletedQueries = queries.deleteAllBySourceIds(demoIds)
            sources.deleteAllByIdInBatch(demoIds)
            DemoDataClearedDto(demoIds.size, deletedQueries, deletedPostings, backup)
        }!!
        log.info(
            "Cleared demo data: {} sources, {} queries, {} postings (backup: {})",
            result.sources, result.queries, result.postings, backup ?: "none",
        )
        return result
    }

    /** H2 online backup into <data-dir>/backups; returns the path relative to the data folder, or null for in-memory databases. */
    private fun backup(): String? {
        val url = jdbc.dataSource?.connection?.use { it.metaData.url } ?: return null
        if (!url.startsWith("jdbc:h2:file:")) return null
        val stamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneOffset.UTC).format(clock.instant())
        val dir = Path.of(dataDir).resolve("backups")
        Files.createDirectories(dir)
        val file = dir.resolve("jobsearch-before-clear-demo-$stamp.zip").toAbsolutePath()
        jdbc.execute("BACKUP TO '${file.toString().replace("'", "''")}'")
        return Path.of(dataDir).toAbsolutePath().relativize(file).toString().replace('\\', '/')
    }
}
