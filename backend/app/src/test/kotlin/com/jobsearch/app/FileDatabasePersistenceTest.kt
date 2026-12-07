package com.jobsearch.app

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.springframework.boot.builder.SpringApplicationBuilder
import org.springframework.jdbc.core.JdbcTemplate
import java.nio.file.Path
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.test.assertEquals

/** The default (non-test) configuration uses a file database; data must survive a restart. */
class FileDatabasePersistenceTest {

    @TempDir
    lateinit var dataDir: Path

    private fun start() = SpringApplicationBuilder(JobSearchApplication::class.java).run(
        "--jobsearch.data-dir=${dataDir.toAbsolutePath().invariantSeparatorsPathString}",
        "--server.port=0",
    )

    @Test
    fun `data is kept after the application restarts`() {
        start().use { ctx ->
            ctx.getBean(JdbcTemplate::class.java)
                .update("INSERT INTO job_source (name, type) VALUES ('Persisted', 'LINKEDIN')")
        }

        start().use { ctx ->
            val count = ctx.getBean(JdbcTemplate::class.java)
                .queryForObject("SELECT COUNT(*) FROM job_source WHERE name = 'Persisted'", Int::class.java)
            assertEquals(1, count)
        }
    }
}
