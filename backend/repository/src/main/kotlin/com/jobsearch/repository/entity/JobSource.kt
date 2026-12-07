package com.jobsearch.repository.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant

/** A place job openings are fetched from, e.g. a LinkedIn account or another job board. */
@Entity
@Table(name = "job_source")
class JobSource(
    @Column(nullable = false, length = 100)
    var name: String,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    var type: SourceType,

    @Column(nullable = false)
    var enabled: Boolean = true,

    @Column(name = "poll_interval_seconds", nullable = false)
    var pollIntervalSeconds: Int = 60,

    @Column(name = "created_at", nullable = false, updatable = false)
    var createdAt: Instant = Instant.now(),

    /** Paused statuses are set by SourceStatusService; the poller only runs ACTIVE sources. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    var status: SourceStatus = SourceStatus.ACTIVE,

    /** Why the source was paused, e.g. "LinkedIn showed a login page"; null while ACTIVE. */
    @Column(name = "status_reason", length = 1000)
    var statusReason: String? = null,

    /** When [status] last changed; null if it never has. */
    @Column(name = "status_changed_at")
    var statusChangedAt: Instant? = null,

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    override fun toString() = "JobSource(id=$id, name=$name, type=$type, enabled=$enabled, status=$status)"
}
