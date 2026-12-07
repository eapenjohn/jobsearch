package com.jobsearch.service

/** The request conflicts with the current state (duplicate name, entity still in use, ...). Mapped to HTTP 409. */
class ConflictException(val code: String, message: String) : RuntimeException(message)
