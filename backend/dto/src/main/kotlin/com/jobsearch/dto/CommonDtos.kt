package com.jobsearch.dto

/** One page of results. [page] is zero-based. */
data class PageResponse<T>(
    val items: List<T>,
    val page: Int,
    val size: Int,
    val total: Long,
) {
    val totalPages: Int get() = if (size <= 0) 0 else ((total + size - 1) / size).toInt()
}

/** Error body returned by every endpoint, e.g. {"code":"VALIDATION_FAILED","message":"...","fieldErrors":[...]} */
data class ErrorResponse(
    val code: String,
    val message: String,
    val fieldErrors: List<FieldErrorDto> = emptyList(),
)

data class FieldErrorDto(
    val field: String,
    val message: String,
)
