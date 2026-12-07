package com.jobsearch.controller

import com.jobsearch.service.InvalidRequestException
import org.springframework.data.domain.PageRequest

internal object Paging {
    const val MAX_SIZE = 100

    fun of(page: Int, size: Int): PageRequest {
        if (page < 0) throw InvalidRequestException("page", "must be 0 or greater")
        if (size !in 1..MAX_SIZE) throw InvalidRequestException("size", "must be between 1 and $MAX_SIZE")
        return PageRequest.of(page, size)
    }
}
