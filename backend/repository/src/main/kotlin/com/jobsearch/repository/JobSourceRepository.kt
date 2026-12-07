package com.jobsearch.repository

import com.jobsearch.repository.entity.JobSource
import com.jobsearch.repository.entity.SourceType
import org.springframework.data.jpa.repository.JpaRepository

interface JobSourceRepository : JpaRepository<JobSource, Long> {
    fun findAllByEnabledTrue(): List<JobSource>

    fun existsByName(name: String): Boolean

    fun findByName(name: String): JobSource?

    fun findAllByType(type: SourceType): List<JobSource>
}
