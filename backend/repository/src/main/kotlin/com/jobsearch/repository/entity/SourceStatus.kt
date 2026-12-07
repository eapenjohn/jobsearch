package com.jobsearch.repository.entity

/**
 * Whether a [JobSource] may be polled. Separate from `enabled`, which is your on/off switch:
 * a status other than [ACTIVE] is set by the app when the source needs your attention (ADR 001).
 */
enum class SourceStatus {
    /** Polled normally (if enabled). */
    ACTIVE,

    /** The source showed a login page; sign in again, then resume it. */
    NEEDS_LOGIN,

    /** The source showed a security checkpoint, CAPTCHA or unusual-activity warning; wait, then resume it. */
    PAUSED_CHECKPOINT,
}
