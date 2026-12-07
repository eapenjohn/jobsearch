package com.jobsearch.repository

import com.jobsearch.repository.entity.JobPosting
import com.jobsearch.repository.entity.JobSource
import jakarta.persistence.criteria.Predicate
import org.springframework.data.jpa.domain.Specification
import java.time.Instant

object JobPostingSpecifications {

    private const val ESCAPE = '\\'

    fun matching(filter: JobPostingFilter): Specification<JobPosting> = Specification { root, _, cb ->
        val predicates = mutableListOf<Predicate>()

        filter.sourceIds?.takeIf { it.isNotEmpty() }?.let { ids ->
            predicates += root.get<JobSource>("source").get<Long>("id").`in`(ids)
        }
        filter.applied?.let { predicates += cb.equal(root.get<Boolean>("applied"), it) }
        filter.discoveredAfter?.let { predicates += cb.greaterThan(root.get<Instant>("discoveredAt"), it) }
        filter.keyword?.trim()?.takeIf { it.isNotEmpty() }?.let { keyword ->
            val pattern = "%" + escapeLike(keyword.lowercase()) + "%"
            predicates += cb.or(
                cb.like(cb.lower(root.get("title")), pattern, ESCAPE),
                cb.like(cb.lower(root.get("company")), pattern, ESCAPE),
            )
        }
        cb.and(*predicates.toTypedArray())
    }

    /** Treat %, _ and the escape character in user input literally. */
    internal fun escapeLike(value: String): String =
        value.replace("$ESCAPE", "$ESCAPE$ESCAPE").replace("%", "$ESCAPE%").replace("_", "${ESCAPE}_")
}
