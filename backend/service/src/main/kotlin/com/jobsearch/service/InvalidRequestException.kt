package com.jobsearch.service

/**
 * A request parameter is invalid. Mapped to HTTP 400 with a field-level error by the
 * controller layer's error handler (#11).
 */
class InvalidRequestException(val field: String, message: String) : RuntimeException(message)
