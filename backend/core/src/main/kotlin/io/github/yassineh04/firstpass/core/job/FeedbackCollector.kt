package io.github.yassineh04.firstpass.core.job

import io.github.yassineh04.firstpass.core.finding.Feedback
import io.github.yassineh04.firstpass.core.github.CommentFeedbackPort
import io.github.yassineh04.firstpass.core.store.CommentedFinding
import io.github.yassineh04.firstpass.core.store.FeedbackStore
import io.github.yassineh04.firstpass.core.store.InstallationStore
import io.github.yassineh04.firstpass.core.store.MetricsStore
import io.github.yassineh04.firstpass.core.webhook.Job

/**
 * Reads, when a pull request closes, what people made of the inline comments FirstPass published on
 * it (ADR 0024), and adds what changed to the counters of the day each review started.
 *
 * Each feedback is written first, only if the finding still has the feedback that was read; the
 * counters then get the difference. A crash in between leaves a change uncounted, never counted
 * twice, and a replayed job finds every feedback already written and changes nothing. A pull request
 * closed again after a reopening is read again: a comment whose feedback changed leaves one counter
 * for the other.
 */
class FeedbackCollector(
    private val installations: InstallationStore,
    private val store: FeedbackStore,
    private val github: CommentFeedbackPort,
    private val metrics: MetricsStore,
) {
    /** The number of comments whose feedback changed. GitHub is only asked when there is a comment to read. */
    fun collect(job: Job.PullRequestClosed): Int {
        val commented = store.commentedFindings(job.repository.id, job.pullRequest)
        if (commented.isEmpty() || !canRead(job.installationId)) return 0
        val signals = github.commentSignals(job.installationId, job.repository, job.pullRequest)
        val changes =
            commented.mapNotNull { finding ->
                val feedback = Feedback.of(signals[finding.commentId])
                val recorded =
                    feedback != finding.feedback &&
                        store.recordFeedback(finding.runId, finding.index, finding.feedback, feedback)
                if (recorded) Change(finding, feedback) else null
            }
        changes.groupBy { it.finding.reviewDay }.forEach { (day, onDay) ->
            val accepted = onDay.sumOf { it.delta(Feedback.ACCEPTED) }
            val rejected = onDay.sumOf { it.delta(Feedback.REJECTED) }
            if (accepted != 0 || rejected != 0) {
                metrics.addFeedback(job.repository.id, day.toString(), accepted, rejected)
            }
        }
        return changes.size
    }

    /** A suspended installation cannot read the repository: its reviews keep the feedback they had. */
    private fun canRead(installationId: Long): Boolean = installations.installation(installationId)?.suspended == false

    private class Change(
        val finding: CommentedFinding,
        val feedback: Feedback,
    ) {
        /** What the change adds to the counter of [counted]: one in, one out, or nothing. */
        fun delta(counted: Feedback): Int = count(feedback == counted) - count(finding.feedback == counted)

        private fun count(matches: Boolean) = if (matches) 1 else 0
    }
}
