package com.jobsearch.controller

import com.jobsearch.dto.ErrorResponse
import com.jobsearch.dto.FieldErrorDto
import com.jobsearch.service.ConflictException
import com.jobsearch.service.InvalidRequestException
import com.jobsearch.service.NotFoundException
import com.jobsearch.service.polling.SourceNotFoundException
import com.jobsearch.service.polling.SourceNotPollableException
import com.jobsearch.service.source.linkedin.ManagedBySettingsException
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.http.HttpStatusCode
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.HttpMediaTypeNotSupportedException
import org.springframework.web.HttpRequestMethodNotSupportedException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.MissingServletRequestParameterException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.method.annotation.HandlerMethodValidationException
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException
import org.springframework.web.server.ResponseStatusException
import org.springframework.web.servlet.resource.NoResourceFoundException

/**
 * Turns every error from the REST API into the common [ErrorResponse] body:
 * 400 for invalid input (with field errors), 404 for unknown ids or paths, 409 for conflicts,
 * and 500 for anything unexpected. Stack traces are logged, never returned.
 */
@RestControllerAdvice
class ApiExceptionHandler {
    private val log = LoggerFactory.getLogger(javaClass)

    // --- 400 ----------------------------------------------------------------------------------

    @ExceptionHandler(MethodArgumentNotValidException::class)
    fun invalidBody(e: MethodArgumentNotValidException) = badRequest(
        e.bindingResult.fieldErrors.map { FieldErrorDto(it.field, it.defaultMessage ?: "is invalid") }
            .sortedBy { it.field },
    )

    @ExceptionHandler(HandlerMethodValidationException::class)
    fun invalidParameters(e: HandlerMethodValidationException) = badRequest(
        e.parameterValidationResults.flatMap { result ->
            result.resolvableErrors.map { FieldErrorDto(result.methodParameter.parameterName ?: "parameter", it.defaultMessage ?: "is invalid") }
        },
    )

    @ExceptionHandler(InvalidRequestException::class)
    fun invalidRequest(e: InvalidRequestException) = badRequest(listOf(FieldErrorDto(e.field, e.message ?: "is invalid")))

    @ExceptionHandler(MethodArgumentTypeMismatchException::class)
    fun typeMismatch(e: MethodArgumentTypeMismatchException) = badRequest(
        listOf(FieldErrorDto(e.name, "must be a valid ${e.requiredType?.simpleName?.lowercase() ?: "value"}")),
    )

    @ExceptionHandler(MissingServletRequestParameterException::class)
    fun missingParameter(e: MissingServletRequestParameterException) =
        badRequest(listOf(FieldErrorDto(e.parameterName, "is required")))

    @ExceptionHandler(HttpMessageNotReadableException::class)
    fun unreadableBody(e: HttpMessageNotReadableException): ResponseEntity<ErrorResponse> {
        val field = jsonPath(e)
        return error(
            HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST",
            if (field != null) "Request body has an invalid value for '$field'" else "Request body is missing or is not valid JSON",
            listOfNotNull(field?.let { FieldErrorDto(it, "has an invalid value or type") }),
        )
    }

    // --- 404 / 409 ----------------------------------------------------------------------------

    @ExceptionHandler(NotFoundException::class, SourceNotFoundException::class)
    fun notFound(e: RuntimeException) = error(HttpStatus.NOT_FOUND, "NOT_FOUND", e.message ?: "Not found")

    @ExceptionHandler(NoResourceFoundException::class)
    fun noRoute(e: NoResourceFoundException) = error(HttpStatus.NOT_FOUND, "NOT_FOUND", "No endpoint ${e.httpMethod} /${e.resourcePath}")

    @ExceptionHandler(ConflictException::class)
    fun conflict(e: ConflictException) = error(HttpStatus.CONFLICT, e.code, e.message ?: "Conflict")

    @ExceptionHandler(ManagedBySettingsException::class)
    fun managedBySettings(e: ManagedBySettingsException) =
        error(HttpStatus.CONFLICT, "MANAGED_BY_SETTINGS", "This ${e.type} source is ${e.message}; edit the settings file and restart")

    @ExceptionHandler(SourceNotPollableException::class)
    fun notPollable(e: SourceNotPollableException) = error(HttpStatus.CONFLICT, "SOURCE_NOT_POLLABLE", e.message ?: "Conflict")

    // --- other client errors ------------------------------------------------------------------

    @ExceptionHandler(HttpRequestMethodNotSupportedException::class)
    fun methodNotAllowed(e: HttpRequestMethodNotSupportedException) =
        error(HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED", e.message ?: "Method not allowed")

    @ExceptionHandler(HttpMediaTypeNotSupportedException::class)
    fun unsupportedMediaType(e: HttpMediaTypeNotSupportedException) =
        error(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE", "Use Content-Type: application/json")

    @ExceptionHandler(ResponseStatusException::class)
    fun responseStatus(e: ResponseStatusException) =
        error(e.statusCode, HttpStatus.resolve(e.statusCode.value())?.name ?: "ERROR", e.reason ?: e.message)

    // --- 500 ----------------------------------------------------------------------------------

    @ExceptionHandler(Exception::class)
    fun unexpected(e: Exception): ResponseEntity<ErrorResponse> {
        log.error("Unhandled error in REST API", e)
        return error(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "An unexpected error occurred")
    }

    // --- helpers ------------------------------------------------------------------------------

    private fun badRequest(fieldErrors: List<FieldErrorDto>) =
        error(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Request validation failed", fieldErrors)

    private fun error(status: HttpStatusCode, code: String, message: String, fieldErrors: List<FieldErrorDto> = emptyList()) =
        ResponseEntity.status(status).body(ErrorResponse(code, message, fieldErrors))

    /** Field path of a JSON mapping error (e.g. an unknown enum value), if Jackson reports one. */
    private fun jsonPath(e: HttpMessageNotReadableException): String? {
        var cause: Throwable? = e.cause
        while (cause != null) {
            if (cause is tools.jackson.databind.DatabindException) {
                return cause.path.mapNotNull { it.propertyName ?: it.index.takeIf { i -> i >= 0 }?.toString() }
                    .joinToString(".").ifEmpty { null }
            }
            cause = cause.cause
        }
        return null
    }
}
