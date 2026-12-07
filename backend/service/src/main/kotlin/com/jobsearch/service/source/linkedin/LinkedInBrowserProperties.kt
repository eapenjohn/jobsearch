package com.jobsearch.service.source.linkedin

import org.springframework.boot.context.properties.ConfigurationProperties
import java.nio.file.Path
import java.time.Duration

/**
 * Browser settings for the LinkedIn source (ADR 001), set in `linkedin.yml` under
 * `jobsearch.sources.linkedin.browser`. The rest of `jobsearch.sources.linkedin` (searches, poll interval, ...)
 * is bound separately.
 */
@ConfigurationProperties("jobsearch.sources.linkedin.browser")
data class LinkedInBrowserProperties(
    /**
     * Persistent Chromium profile that is **already signed in** to LinkedIn; the app never signs in itself.
     * It holds the session cookies, so it must stay in the git-ignored data folder and never be shared.
     * linkedin.yml sets it to `${jobsearch.data-dir}/browser/linkedin`.
     */
    val profileDir: Path = Path.of("data", "browser", "linkedin"),
    /** Polls run without a window. */
    val headless: Boolean = true,
    /** Timeout for each page navigation. */
    val navigationTimeout: Duration = Duration.ofSeconds(30),
) {
    init {
        require(!navigationTimeout.isNegative && !navigationTimeout.isZero) {
            "jobsearch.sources.linkedin.browser.navigation-timeout must be positive"
        }
    }
}
