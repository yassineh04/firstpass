package io.github.yassineh04.firstpass.core.job

import io.github.yassineh04.firstpass.core.github.GitHubPort
import io.github.yassineh04.firstpass.core.github.PullRequestDetails
import io.github.yassineh04.firstpass.core.publish.CommandReplies
import io.github.yassineh04.firstpass.core.settings.ReviewLanguage
import io.github.yassineh04.firstpass.core.settings.SettingsResolver
import io.github.yassineh04.firstpass.core.store.InstallationStore
import io.github.yassineh04.firstpass.core.store.PullRequestState
import io.github.yassineh04.firstpass.core.store.PullRequestStateStore
import io.github.yassineh04.firstpass.core.store.RepositorySettingsStore
import io.github.yassineh04.firstpass.core.webhook.Job
import io.github.yassineh04.firstpass.core.webhook.PullRequestCommand
import io.github.yassineh04.firstpass.core.webhook.ReviewTrigger

/** Why a command did nothing. */
enum class CommandStop {
    /** The installation is suspended or gone, or FirstPass does not review the repository. */
    INACTIVE,

    /** The author of the comment cannot push to the repository. */
    NOT_ALLOWED,

    CLOSED,
}

/** How a command ended, for the worker's logs. */
sealed interface CommandResult {
    data class Ignored(
        val reason: CommandStop,
    ) : CommandResult

    /** The command changed what it had to and answered with a comment. */
    data object Answered : CommandResult

    data class Reviewed(
        val result: ReviewJobResult,
    ) : CommandResult
}

/**
 * Runs a `/firstpass` command (ADR 0022), only on an open pull request of a repository FirstPass
 * reviews, and only for someone who can push to it. Anything else does nothing, without a word.
 *
 * `review` runs a full review of the head now, even on a paused pull request or a head already
 * reviewed; its check run is the acknowledgement. `pause`, `resume` and `help` answer with a
 * comment, in the language of the repository: the app may not add a reaction to a comment.
 */
class CommandJobHandler(
    private val github: GitHubPort,
    private val installations: InstallationStore,
    private val pullRequests: PullRequestStateStore,
    private val repositorySettings: RepositorySettingsStore,
    private val reviews: ReviewJobHandler,
    private val transparencyUrl: String,
) {
    fun handle(job: Job.Command): CommandResult {
        val stop =
            when {
                !active(job) -> CommandStop.INACTIVE
                !github.canPush(job.installationId, job.repository, job.author) -> CommandStop.NOT_ALLOWED
                else -> null
            }
        if (stop != null) return CommandResult.Ignored(stop)
        val pullRequest = github.pullRequest(job.installationId, job.repository, job.pullRequest)
        return when {
            !pullRequest.open -> CommandResult.Ignored(CommandStop.CLOSED)
            job.command == PullRequestCommand.REVIEW -> CommandResult.Reviewed(reviews.handle(review(job, pullRequest)))
            else -> answer(job, pullRequest)
        }
    }

    private fun active(job: Job.Command): Boolean {
        val installation = installations.installation(job.installationId)
        val repository = installations.repository(job.installationId, job.repository.id)
        return installation != null && !installation.suspended && repository?.reviewable == true
    }

    /** The review job of the current head, with the command's delivery as its id. */
    private fun review(
        job: Job.Command,
        pullRequest: PullRequestDetails,
    ) = Job.Review(
        job.deliveryId,
        job.receivedAt,
        job.installationId,
        job.repository,
        job.pullRequest,
        pullRequest.headSha,
        pullRequest.baseSha,
        ReviewTrigger.COMMAND,
    )

    /** The state changes first: a reply that fails is posted again when the job is replayed. */
    private fun answer(
        job: Job.Command,
        pullRequest: PullRequestDetails,
    ): CommandResult {
        val state =
            pullRequests.state(job.repository.id, job.pullRequest)
                ?: PullRequestState(job.repository.id, job.pullRequest)
        when (job.command) {
            PullRequestCommand.PAUSE -> pullRequests.save(state.copy(paused = true))
            PullRequestCommand.RESUME -> pullRequests.save(state.copy(paused = false))
            PullRequestCommand.REVIEW, PullRequestCommand.HELP -> Unit
        }
        val reply = CommandReplies.reply(job.command, language(job, pullRequest), transparencyUrl)
        github.postComment(job.installationId, job.repository, job.pullRequest, reply)
        return CommandResult.Answered
    }

    /** The review language: the dashboard's, unless `.firstpass.yml` on the base branch sets another. */
    private fun language(
        job: Job.Command,
        pullRequest: PullRequestDetails,
    ): ReviewLanguage {
        val config = github.repositoryConfig(job.installationId, job.repository, pullRequest.baseRef)
        return SettingsResolver.resolve(repositorySettings.settings(job.repository.id), config?.overrides).language
    }
}
