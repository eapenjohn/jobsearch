package com.jobsearch.app

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.annotation.Transactional
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class DatabaseMigrationTest {

    @Autowired
    private lateinit var jdbc: JdbcTemplate

    @Test
    fun `flyway applies V1 successfully`() {
        val applied = jdbc.queryForList(
            "SELECT \"version\" FROM \"flyway_schema_history\" WHERE \"success\" = TRUE",
            String::class.java,
        )
        assertTrue("1" in applied, "V1 should be applied, got $applied")
    }

    @Test
    fun `tables from V1 exist`() {
        val tables = jdbc.queryForList(
            "SELECT LOWER(TABLE_NAME) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA = 'PUBLIC'",
            String::class.java,
        )
        listOf("job_source", "search_query", "job_posting").forEach {
            assertTrue(it in tables, "missing table $it in $tables")
        }
    }

    @Test
    fun `job_posting has indexes on discovered_at, posted_at and applied`() {
        val indexes = jdbc.queryForList(
            "SELECT LOWER(INDEX_NAME) FROM INFORMATION_SCHEMA.INDEXES WHERE LOWER(TABLE_NAME) = 'job_posting'",
            String::class.java,
        )
        listOf("ix_job_posting_discovered_at", "ix_job_posting_posted_at", "ix_job_posting_applied").forEach {
            assertTrue(it in indexes, "missing index $it in $indexes")
        }
    }

    @Test
    fun `V5 adds search_url and config_key to search_query, unique per source`() {
        val columns = jdbc.queryForList(
            "SELECT LOWER(COLUMN_NAME) AS c, CHARACTER_MAXIMUM_LENGTH AS l, IS_NULLABLE AS n FROM INFORMATION_SCHEMA.COLUMNS " +
                "WHERE LOWER(TABLE_NAME) = 'search_query' AND LOWER(COLUMN_NAME) IN ('search_url', 'config_key')",
        ).associate { (it["C"] as String) to ((it["L"] as Number).toInt() to it["N"]) }
        assertEquals(mapOf("search_url" to (2048 to "YES"), "config_key" to (100 to "YES")), columns)

        val a = insertSource("Source A")
        val b = insertSource("Source B")
        val insert = "INSERT INTO search_query (source_id, keywords, config_key) VALUES (?, 'k', ?)"
        jdbc.update(insert, a, "kotlin")
        jdbc.update(insert, b, "kotlin")
        jdbc.update(insert, a, null)
        jdbc.update(insert, a, null)
        assertThrows<DataIntegrityViolationException> { jdbc.update(insert, a, "kotlin") }
    }

    @Test
    fun `same external id from the same source is rejected`() {
        val sourceId = insertSource("LinkedIn test")
        insertPosting(sourceId, "ext-1")

        assertThrows<DataIntegrityViolationException> { insertPosting(sourceId, "ext-1") }
    }

    @Test
    fun `same external id from different sources is allowed`() {
        insertPosting(insertSource("Source A"), "ext-1")
        insertPosting(insertSource("Source B"), "ext-1")

        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM job_posting", Int::class.java))
    }

    @Test
    fun `V4 adds job_source status columns, defaulting existing rows to ACTIVE`() {
        val applied = jdbc.queryForList(
            "SELECT \"version\" FROM \"flyway_schema_history\" WHERE \"success\" = TRUE",
            String::class.java,
        )
        assertTrue("4" in applied, "V4 should be applied, got $applied")

        val id = insertSource("Status default")
        val row = jdbc.queryForMap("SELECT status, status_reason, status_changed_at FROM job_source WHERE id = ?", id)
        assertEquals("ACTIVE", row["STATUS"])
        assertEquals(null, row["STATUS_REASON"])
        assertEquals(null, row["STATUS_CHANGED_AT"])
    }

    private fun insertSource(name: String): Long {
        jdbc.update("INSERT INTO job_source (name, type) VALUES (?, 'LINKEDIN')", name)
        return jdbc.queryForObject("SELECT id FROM job_source WHERE name = ?", Long::class.java, name)!!
    }

    private fun insertPosting(sourceId: Long, externalId: String) {
        jdbc.update(
            """
            INSERT INTO job_posting (source_id, external_id, title, url, discovered_at)
            VALUES (?, ?, 'Kotlin Developer', 'https://example.com/job', CURRENT_TIMESTAMP)
            """.trimIndent(),
            sourceId, externalId,
        )
    }
}
