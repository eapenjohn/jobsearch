package com.jobsearch.service.jobs

import com.jobsearch.service.InvalidRequestException
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.junit.jupiter.api.assertThrows
import java.time.Duration
import kotlin.test.assertEquals

class SinceParserTest {

    @ParameterizedTest
    @CsvSource("30s,PT30S", "1m,PT1M", "5m,PT5M", "10m,PT10M", "1h,PT1H", "1d,PT24H", "365d,PT8760H")
    fun `valid values`(input: String, expected: String) {
        assertEquals(Duration.parse(expected), SinceParser.parse(input))
    }

    @ParameterizedTest
    @ValueSource(strings = ["", "5", "m", "0m", "-5m", "5 m", " 5m", "5M", "1.5h", "5min", "PT5M", "5w", "366d", "1000000m", "05m"])
    fun `invalid values are rejected with a field error`(input: String) {
        val e = assertThrows<InvalidRequestException> { SinceParser.parse(input) }
        assertEquals("since", e.field)
    }
}
