package com.jobsearch.service.source.linkedin

import org.slf4j.LoggerFactory
import org.springframework.boot.ApplicationArguments
import org.springframework.boot.ApplicationRunner
import org.springframework.boot.ExitCodeGenerator
import org.springframework.stereotype.Component

/**
 * The `linkedin-login` setup command (ADR 001). Started with `--linkedin-login`, it opens a visible browser on the
 * LinkedIn profile at the login page and waits for you to sign in by hand. The app then exits (see `main`).
 * Without the option it does nothing.
 */
@Component
class LinkedInLoginCommand(
    private val browser: LinkedInBrowser,
    private val properties: LinkedInBrowserProperties,
) : ApplicationRunner, ExitCodeGenerator {

    private val log = LoggerFactory.getLogger(javaClass)
    private var exitCode = 0

    override fun run(args: ApplicationArguments) {
        if (!args.containsOption(OPTION)) return
        log.info(
            "Opening a browser window on profile {}. Sign in to LinkedIn there; the app never sees your password.",
            properties.profileDir.toAbsolutePath(),
        )
        val outcome = try {
            browser.login(headless = false)
        } catch (e: Exception) {
            log.error("linkedin-login failed: {}", e.message)
            exitCode = 1
            return
        }
        when (outcome) {
            LoginOutcome.SIGNED_IN -> log.info("Signed in. The session is saved in the browser profile; polling can reuse it.")
            LoginOutcome.WINDOW_CLOSED -> log.warn("The browser window was closed before sign-in finished.")
            LoginOutcome.TIMED_OUT -> log.warn("Gave up waiting for sign-in after {}.", properties.loginTimeout)
        }
        exitCode = if (outcome == LoginOutcome.SIGNED_IN) 0 else 1
    }

    override fun getExitCode() = exitCode

    companion object {
        /** Command-line option, e.g. `-Dspring-boot.run.arguments=--linkedin-login`. */
        const val OPTION = "linkedin-login"

        /** True when [args] ask for the login command. */
        fun isRequested(args: Array<out String>) = args.any { it == "--$OPTION" || it.startsWith("--$OPTION=") }

        /**
         * Extra arguments for a login run: no web server (so it doesn't clash with a running app's port) and
         * no background polling (so nothing else uses the browser profile meanwhile).
         */
        val LOGIN_RUN_ARGS = arrayOf("--spring.main.web-application-type=none", "--jobsearch.polling.enabled=false")
    }
}
