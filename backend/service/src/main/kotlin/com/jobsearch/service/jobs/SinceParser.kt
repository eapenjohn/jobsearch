package com.jobsearch.service.jobs

import com.jobsearch.service.InvalidRequestException
import java.time.Duration

/**
 * Parses the `since` filter: a positive whole number followed by one unit letter,
 * e.g. `30s`, `1m`, `5m`, `10m`, `1h`, `1d`. Anything else (spaces, decimals, ISO-8601, `0m`,
 * unknown units, more than 365 days) is rejected.
 */
object SinceParser {
    val MAX: Duration = Duration.ofDays(365)
    private val PATTERN = Regex("""([1-9][0-9]{0,5})([smhd])""")

    fun parse(value: String): Duration {
        val match = PATTERN.matchEntire(value)
            ?: throw invalid(value, "use a positive number followed by s, m, h or d, e.g. 5m, 1h or 1d")
        val amount = match.groupValues[1].toLong()
        val duration = when (match.groupValues[2]) {
            "s" -> Duration.ofSeconds(amount)
            "m" -> Duration.ofMinutes(amount)
            "h" -> Duration.ofHours(amount)
            else -> Duration.ofDays(amount)
        }
        if (duration > MAX) throw invalid(value, "must be at most 365d")
        return duration
    }

    private fun invalid(value: String, hint: String) =
        InvalidRequestException("since", "Invalid value '$value' for since: $hint")
}
