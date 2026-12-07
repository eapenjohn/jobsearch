package com.jobsearch.repository.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.Lob
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import java.time.Instant

/**
 * A job opening discovered on a [JobSource]. Unique per (source, externalId).
 * [discoveredAt] is when this app first saw the posting and drives the 1/5/10-minute filters;
 * [postedAt] is whatever the source reports and is often coarse.
 */
@Entity
@Table(name = "job_posting")
class JobPosting(
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "source_id", nullable = false)
    var source: JobSource,

    @Column(name = "external_id", nullable = false, length = 255)
    var externalId: String,

    @Column(nullable = false, length = 500)
    var title: String,

    @Column(nullable = false, length = 2048)
    var url: String,

    @Column(name = "discovered_at", nullable = false)
    var discoveredAt: Instant = Instant.now(),

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "search_query_id")
    var searchQuery: SearchQuery? = null,

    @Column(length = 255)
    var company: String? = null,

    @Column(length = 255)
    var location: String? = null,

    @Lob
    @Column
    var description: String? = null,

    @Column(name = "posted_at")
    var postedAt: Instant? = null,

    @Column(nullable = false)
    var applied: Boolean = false,

    @Column(name = "applied_at")
    var appliedAt: Instant? = null,

    @Column(length = 4000)
    var notes: String? = null,

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    override fun toString() = "JobPosting(id=$id, externalId=$externalId, title=$title, applied=$applied)"
}
