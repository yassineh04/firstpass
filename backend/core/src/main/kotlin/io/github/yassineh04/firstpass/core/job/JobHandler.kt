package io.github.yassineh04.firstpass.core.job

import io.github.yassineh04.firstpass.core.webhook.InstallationChange
import io.github.yassineh04.firstpass.core.webhook.Job
import io.github.yassineh04.firstpass.core.webhook.PullRequestCommand

/** How a job ended, for the worker's logs. */
sealed interface JobOutcome {
    data class Reviewed(
        val result: ReviewJobResult,
    ) : JobOutcome

    /** [repositories] repositories were recorded or purged. */
    data class InstallationUpdated(
        val change: InstallationChange,
        val repositories: Int,
    ) : JobOutcome

    /**
     * [known] is false when FirstPass remembered nothing about the pull request; [feedbackChanged]
     * counts the comments whose feedback changed.
     */
    data class ClosingRecorded(
        val known: Boolean,
        val feedbackChanged: Int,
    ) : JobOutcome

    data class CommandHandled(
        val command: PullRequestCommand,
        val result: CommandResult,
    ) : JobOutcome
}

/** The worker's single way into core: each job goes to the handler of its kind. */
class JobHandler(
    private val reviews: ReviewJobHandler,
    private val installations: InstallationJobHandler,
    private val closings: PullRequestClosedHandler,
    private val commands: CommandJobHandler,
) {
    fun handle(job: Job): JobOutcome =
        when (job) {
            is Job.Review -> JobOutcome.Reviewed(reviews.handle(job))
            is Job.Installation -> JobOutcome.InstallationUpdated(job.change, installations.handle(job))
            is Job.PullRequestClosed -> closings.handle(job)
            is Job.Command -> JobOutcome.CommandHandled(job.command, commands.handle(job))
        }
}
