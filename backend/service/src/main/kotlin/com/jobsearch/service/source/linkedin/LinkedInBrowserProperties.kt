package com.jobsearch.service.source.linkedin

import org.springframework.boot.context.properties.ConfigurationProperties
import java.nio.file.Path
import java.time.Duration

/**
 * Browser settings for the LinkedIn source (ADR 001, #33), set in `linkedin.yml` under
 * `jobsearch.sources.linkedin.browser`. The rest of `jobsearch.sources.linkedin` (searches, poll interval, ...)
 * is bound separately.
 */
@ConfigurationProperties("jobsearch.sources.linkedin.browser")
data class LinkedInBrowserProperties(
    /**
     * Persistent Chromium profile. It holds the LinkedIn session cookies, so it must stay in the
     * git-ignored data folder and never be shared. linkedin.yml sets it to `${jobsearch.data-dir}/browser/linkedin`.
     */
    val profileDir: Path = Path.of("data", "browser", "linkedin"),
    /** Polls run without a window. The `linkedin-login` command always opens a visible one. */
    val headless: Boolean = true,
    /** Timeout for each page navigation. */
    val navigationTimeout: Duration = Duration.ofSeconds(30),
    /** Page the `linkedin-login` command opens. */
    val loginUrl: String = "https://www.linkedin.com/login",
    /** `linkedin-login` treats the sign-in as done once any tab's URL matches this regular expression. */
    val loginSuccessUrl: String = "https://www\\.linkedin\\.com/(feed|jobs|mynetwork|in)(/.*)?",
    /** How long `linkedin-login` waits for you to sign in before giving up. */
    val loginTimeout: Duration = Duration.ofMinutes(10),
) {
    init {
        require(!navigationTimeout.isNegative && !navigationTimeout.isZero) {
            "jobsearch.sources.linkedin.browser.navigation-timeout must be positive"
        }
        require(!loginTimeout.isNegative && !loginTimeout.isZero) {
            "jobsearch.sources.linkedin.browser.login-timeout must be positive"
        }
        require(loginUrl.isNotBlank()) { "jobsearch.sources.linkedin.browser.login-url must not be blank" }
        // Fails fast on an invalid pattern.
        Regex(loginSuccessUrl)
    }
}
