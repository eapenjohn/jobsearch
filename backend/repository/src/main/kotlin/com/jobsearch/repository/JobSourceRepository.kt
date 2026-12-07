package com.jobsearch.repository

import com.jobsearch.repository.entity.JobSource
import com.jobsearch.repository.entity.SourceType
import org.springframework.data.jpa.repository.JpaRepository

interface JobSourceRepository : JpaRepository<JobSource, Long> {
    fun findAllByEnabledTrue(): List<JobSource>

    fun findAllByTypeOrderByIdAsc(type: SourceType): List<JobSource>

    fun findByName(name: String): JobSource?
}
