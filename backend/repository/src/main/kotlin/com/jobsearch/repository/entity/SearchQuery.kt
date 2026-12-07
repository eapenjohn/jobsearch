package com.jobsearch.repository.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import java.time.Instant

/** A saved search (keywords, location, remote) that is polled on a [JobSource]. */
@Entity
@Table(name = "search_query")
class SearchQuery(
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "source_id", nullable = false)
    var source: JobSource,

    @Column(nullable = false, length = 255)
    var keywords: String,

    @Column(length = 255)
    var location: String? = null,

    @Column(nullable = false)
    var remote: Boolean = false,

    @Column(nullable = false)
    var enabled: Boolean = true,

    @Column(name = "created_at", nullable = false, updatable = false)
    var createdAt: Instant = Instant.now(),

    /** Last time the poller ran this query (successfully or not); null until the first poll. */
    @Column(name = "last_polled_at")
    var lastPolledAt: Instant? = null,

    /** Search URL opened as-is by URL-based sources (LinkedIn); null for keyword-based sources. */
    @Column(name = "search_url", length = 2048)
    var searchUrl: String? = null,

    /** Name of the search in a settings file (linkedin.yml) that manages this query; null otherwise. */
    @Column(name = "config_key", length = 100)
    var configKey: String? = null,

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    override fun toString() = "SearchQuery(id=$id, keywords=$keywords, location=$location, remote=$remote)"
}
