package com.jobsearch.service

/**
 * The requested entity does not exist. Mapped to HTTP 404 by the controller layer
 * (a global error handler follows in #11).
 */
class NotFoundException(val entity: String, val id: Long) : RuntimeException("$entity $id does not exist")
