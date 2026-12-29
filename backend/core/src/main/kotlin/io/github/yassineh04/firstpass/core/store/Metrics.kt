package io.github.yassineh04.firstpass.core.store

import io.github.yassineh04.firstpass.core.finding.Category
import io.github.yassineh04.firstpass.core.finding.Severity
import java.time.LocalDate

/**
 * What one review adds to the daily counters of its repository: its duration, the findings it
 * published inline ([findingsPosted], the ones people can react to) and in the summary only, and
 * every published finding by severity and by category.
 */
data class ReviewMetrics(
    val durationMs: Long,
    val findingsPosted: Int,
    val findingsSummarized: Int,
    val bySeverity: Map<Severity, Int>,
    val byCategory: Map<Category, Int>,
) {
    companion object {
        /**
         * What [run] adds to the counters, with its published [findings]; null when the run does not
         * count. A run counts as a review when the head counts as reviewed: a review was published,
         * or a later push found nothing new. A review that could not answer, was refused by GitHub or
         * the quota, or was overtaken by a newer push does not.
         */
        fun of(
            run: ReviewRunRecord,
            findings: List<FindingRecord>,
        ): ReviewMetrics? =
            if (run.status == RunStatus.PUBLISHED || run.status == RunStatus.NOTHING_NEW) {
                ReviewMetrics(
                    durationMs = run.durationMs,
                    findingsPosted = run.findingsPosted,
                    findingsSummarized = run.findingsSummarized,
                    bySeverity = findings.groupingBy { it.finding.severity }.eachCount(),
                    byCategory = findings.groupingBy { it.finding.category }.eachCount(),
                )
            } else {
                null
            }
    }
}

/**
 * The counters of one repository on one UTC [day]. [accepted] and [rejected] count the inline
 * comments people reacted to; a severity or category without any finding may be left out.
 */
data class DailyMetrics(
    val day: LocalDate,
    val reviews: Int = 0,
    val durationMsTotal: Long = 0,
    val findingsPosted: Int = 0,
    val findingsSummarized: Int = 0,
    val accepted: Int = 0,
    val rejected: Int = 0,
    val bySeverity: Map<Severity, Int> = emptyMap(),
    val byCategory: Map<Category, Int> = emptyMap(),
)

/** The daily counters of each repository, which the worker adds each review and its feedback to. */
interface MetricsStore {
    /** Adds [review] to the counters of [repoId] on [day] (UTC, `yyyy-mm-dd`). */
    fun addReview(
        repoId: Long,
        day: String,
        review: ReviewMetrics,
    )

    /**
     * Adds [accepted] and [rejected] to the counters of [repoId] on [day], the day of the reviews
     * whose comments they count. Either may be negative: a comment whose feedback changed leaves one
     * counter for another.
     */
    fun addFeedback(
        repoId: Long,
        day: String,
        accepted: Int,
        rejected: Int,
    )
}
