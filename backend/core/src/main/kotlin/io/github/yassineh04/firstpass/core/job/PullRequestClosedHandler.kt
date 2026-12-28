package io.github.yassineh04.firstpass.core.job

import io.github.yassineh04.firstpass.core.store.PullRequestStateStore
import io.github.yassineh04.firstpass.core.webhook.Job

/**
 * Remembers when a pull request was closed, so that its state expires 90 days later, then collects
 * the feedback on the comments of its reviews. The closing time is the reception of the webhook, so
 * a replayed job writes the same state.
 */
class PullRequestClosedHandler(
    private val pullRequests: PullRequestStateStore,
    private val feedback: FeedbackCollector,
) {
    /**
     * Unknown when FirstPass remembers nothing about the pull request: it never reviewed it, so
     * there is nothing to do.
     */
    fun handle(job: Job.PullRequestClosed): JobOutcome.ClosingRecorded {
        val state =
            pullRequests.state(job.repository.id, job.pullRequest)
                ?: return JobOutcome.ClosingRecorded(known = false, feedbackChanged = 0)
        pullRequests.save(state.copy(closedAt = job.receivedAt))
        return JobOutcome.ClosingRecorded(known = true, feedbackChanged = feedback.collect(job))
    }
}
