package com.jobsearch.dto

import jakarta.validation.Validation
import jakarta.validation.Validator
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class RequestValidationTest {

    private val factory = Validation.buildDefaultValidatorFactory()
    private val validator: Validator = factory.validator

    @AfterAll
    fun close() = factory.close()

    private fun invalidFields(obj: Any): Set<String> =
        validator.validate(obj).map { it.propertyPath.toString() }.toSet()

    // --- CreateJobSourceRequest -----------------------------------------------------------

    @Test
    fun `valid create source request passes`() {
        assertTrue(invalidFields(CreateJobSourceRequest(name = "LinkedIn", type = JobSourceType.LINKEDIN)).isEmpty())
    }

    @Test
    fun `create source requires name and type`() {
        assertEquals(setOf("name", "type"), invalidFields(CreateJobSourceRequest()))
        assertEquals(setOf("name"), invalidFields(CreateJobSourceRequest(name = "   ", type = JobSourceType.LINKEDIN)))
    }

    @Test
    fun `create source limits name length and poll interval`() {
        val tooLong = CreateJobSourceRequest(name = "x".repeat(101), type = JobSourceType.LINKEDIN)
        assertEquals(setOf("name"), invalidFields(tooLong))

        listOf(9, 86_401).forEach {
            val request = CreateJobSourceRequest(name = "s", type = JobSourceType.LINKEDIN, pollIntervalSeconds = it)
            assertEquals(setOf("pollIntervalSeconds"), invalidFields(request), "interval $it")
        }
        listOf(10, 86_400).forEach {
            val request = CreateJobSourceRequest(name = "s", type = JobSourceType.LINKEDIN, pollIntervalSeconds = it)
            assertTrue(invalidFields(request).isEmpty(), "interval $it")
        }
    }

    // --- UpdateJobSourceRequest -----------------------------------------------------------

    @Test
    fun `empty update is valid (nothing changes)`() {
        assertTrue(invalidFields(UpdateJobSourceRequest()).isEmpty())
    }

    @Test
    fun `update rejects a blank name and an out-of-range interval`() {
        assertEquals(setOf("name"), invalidFields(UpdateJobSourceRequest(name = "  ")))
        assertEquals(setOf("name"), invalidFields(UpdateJobSourceRequest(name = "")))
        assertEquals(setOf("pollIntervalSeconds"), invalidFields(UpdateJobSourceRequest(pollIntervalSeconds = 5)))
    }

    // --- CreateSearchQueryRequest ---------------------------------------------------------

    @Test
    fun `search query requires keywords and limits lengths`() {
        assertTrue(invalidFields(CreateSearchQueryRequest(keywords = "kotlin", location = "Remote")).isEmpty())
        assertEquals(setOf("keywords"), invalidFields(CreateSearchQueryRequest()))
        assertEquals(setOf("keywords"), invalidFields(CreateSearchQueryRequest(keywords = "")))
        assertEquals(
            setOf("keywords", "location"),
            invalidFields(CreateSearchQueryRequest(keywords = "k".repeat(256), location = "l".repeat(256))),
        )
    }

    // --- MarkAppliedRequest ---------------------------------------------------------------

    @Test
    fun `mark applied requires the flag and limits notes`() {
        assertTrue(invalidFields(MarkAppliedRequest(applied = true, notes = "via referral")).isEmpty())
        assertEquals(setOf("applied"), invalidFields(MarkAppliedRequest()))
        assertEquals(setOf("notes"), invalidFields(MarkAppliedRequest(applied = false, notes = "n".repeat(4001))))
    }

    // --- PageResponse ---------------------------------------------------------------------

    @Test
    fun `page response computes total pages`() {
        assertEquals(3, PageResponse(items = listOf(1), page = 0, size = 10, total = 21).totalPages)
        assertEquals(0, PageResponse(items = emptyList<Int>(), page = 0, size = 10, total = 0).totalPages)
    }
}
