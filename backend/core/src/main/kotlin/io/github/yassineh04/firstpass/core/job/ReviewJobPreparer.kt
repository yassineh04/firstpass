package io.github.yassineh04.firstpass.core.job

import io.github.yassineh04.firstpass.core.github.CheckConclusion
import io.github.yassineh04.firstpass.core.github.CheckRunState
import io.github.yassineh04.firstpass.core.github.GitHubPort
import io.github.yassineh04.firstpass.core.github.PullRequestDetails
import io.github.yassineh04.firstpass.core.publish.CheckRunText
import io.github.yassineh04.firstpass.core.publish.CheckRunTexts
import io.github.yassineh04.firstpass.core.publish.Notices
import io.github.yassineh04.firstpass.core.quota.QuotaNotice
import io.github.yassineh04.firstpass.core.quota.QuotaPolicy
import io.github.yassineh04.firstpass.core.quota.QuotaReason
import io.github.yassineh04.firstpass.core.review.PullRequestRules
import io.github.yassineh04.firstpass.core.review.RuleDecision
import io.github.yassineh04.firstpass.core.review.SilentSkip
import io.github.yassineh04.firstpass.core.settings.ConfigIssue
import io.github.yassineh04.firstpass.core.settings.ReviewLanguage
import io.github.yassineh04.firstpass.core.settings.ReviewSettings
import io.github.yassineh04.firstpass.core.settings.SettingsResolver
import io.github.yassineh04.firstpass.core.store.FileSettingsSnapshot
import io.github.yassineh04.firstpass.core.store.InstallationStore
import io.github.yassineh04.firstpass.core.store.PullRequestState
import io.github.yassineh04.firstpass.core.store.PullRequestStateStore
import io.github.yassineh04.firstpass.core.store.RepositorySettingsStore
import io.github.yassineh04.firstpass.core.store.UsageStore
import io.github.yassineh04.firstpass.core.webhook.Job
import io.github.yassineh04.firstpass.core.webhook.ReviewTrigger
import java.time.Clock
import java.time.Instant

/** Why a review job stops before the review itself. */
enum class StopReason {
    INSTALLATION_INACTIVE,
    REPOSITORY_DISABLED,
    PAUSED,
    ALREADY_REVIEWED,
    CLOSED,
    OUTDATED,
    DISABLED_BY_SETTINGS,
    DRAFT,
    BOT_AUTHOR,
    TOO_LARGE,
    QUOTA_REACHED,
}

/** Everything the review needs once the job is allowed to run and its check run exists. */
data class ReviewContext(
    val job: Job.Review,
    val pullRequest: PullRequestDetails,
    val settings: ReviewSettings,
    val configIssues: List<ConfigIssue>,
    val state: PullRequestState,
    val checkRunId: Long,
    val startedAt: Instant,
)

sealed interface Preparation {
    data class Stopped(
        val reason: StopReason,
    ) : Preparation

    data class Ready(
        val context: ReviewContext,
    ) : Preparation
}

/**
 * The first half of a review job: what FirstPass knows without calling GitHub, then the pull
 * request and its settings, the rules that skip it, the daily quota and the check run.
 * Nothing that stops the job before the quota uses any of it.
 */
class ReviewJobPreparer(
    private val github: GitHubPort,
    private val installations: InstallationStore,
    private val pullRequests: PullRequestStateStore,
    private val repositorySettings: RepositorySettingsStore,
    private val usage: UsageStore,
    private val quota: QuotaPolicy,
    private val clock: Clock,
) {
    private val refusal = QuotaRefusal(github, pullRequests, quota)

    fun prepare(job: Job.Review): Preparation {
        val stored =
            pullRequests.state(job.repository.id, job.pullRequest)
                ?: PullRequestState(job.repository.id, job.pullRequest)
        val state = reopened(job, stored)
        val known = knownStop(job, state)
        return if (known != null) Preparation.Stopped(known) else withPullRequest(job, state)
    }

    /** A reopened pull request must not expire like a closed one, even when its head was already reviewed. */
    private fun reopened(
        job: Job.Review,
        state: PullRequestState,
    ): PullRequestState =
        if (job.trigger == ReviewTrigger.REOPENED && state.closedAt != null) {
            state.copy(closedAt = null).also(pullRequests::save)
        } else {
            state
        }

    /**
     * What FirstPass knows without calling GitHub, including a replay of a head already reviewed.
     * `/firstpass review` reviews a paused pull request, and a head already reviewed, all the same.
     */
    private fun knownStop(
        job: Job.Review,
        state: PullRequestState,
    ): StopReason? {
        val installation = installations.installation(job.installationId)
        val repository = installations.repository(job.installationId, job.repository.id)
        return when {
            installation == null || installation.suspended -> StopReason.INSTALLATION_INACTIVE
            repository == null || !repository.reviewable -> StopReason.REPOSITORY_DISABLED
            job.trigger == ReviewTrigger.COMMAND -> null
            state.paused -> StopReason.PAUSED
            state.lastReviewedSha == job.headSha -> StopReason.ALREADY_REVIEWED
            else -> null
        }
    }

    /** A closed pull request, or one with a newer head, is left to the job of that newer push. */
    private fun withPullRequest(
        job: Job.Review,
        state: PullRequestState,
    ): Preparation {
        val pullRequest = github.pullRequest(job.installationId, job.repository, job.pullRequest)
        val stop =
            when {
                !pullRequest.open -> StopReason.CLOSED
                pullRequest.headSha != job.headSha -> StopReason.OUTDATED
                else -> null
            }
        return if (stop != null) Preparation.Stopped(stop) else withSettings(job, state, pullRequest)
    }

    /**
     * The settings of the base branch, then the rules that skip the pull request. A
     * copy of the file, or its absence, is kept for the dashboard (ADR 0017), whatever the rules decide.
     */
    private fun withSettings(
        job: Job.Review,
        state: PullRequestState,
        pullRequest: PullRequestDetails,
    ): Preparation {
        val config = github.repositoryConfig(job.installationId, job.repository, pullRequest.baseRef)
        repositorySettings.recordFile(
            job.repository.id,
            FileSettingsSnapshot.of(pullRequest.baseRef, clock.instant(), config),
        )
        val settings = SettingsResolver.resolve(repositorySettings.settings(job.repository.id), config?.overrides)
        val onDemand = job.trigger == ReviewTrigger.COMMAND
        return when (val decision = PullRequestRules.check(pullRequest.facts(), settings, onDemand)) {
            RuleDecision.Review -> withQuota(job, state, pullRequest, settings, config?.issues.orEmpty())
            is RuleDecision.Skip -> Preparation.Stopped(SKIPS.getValue(decision.reason))
            is RuleDecision.TooLarge -> tooLarge(job, state, decision, settings.language)
        }
    }

    /** One explanatory comment per pull request, however many pushes follow. */
    private fun tooLarge(
        job: Job.Review,
        state: PullRequestState,
        decision: RuleDecision.TooLarge,
        language: ReviewLanguage,
    ): Preparation {
        if (!state.tooLargeNoticePosted) {
            val notice = Notices.tooLarge(decision.changedLines, decision.limit, language)
            github.postComment(job.installationId, job.repository, job.pullRequest, notice)
            pullRequests.save(state.copy(tooLargeNoticePosted = true))
        }
        return Preparation.Stopped(StopReason.TOO_LARGE)
    }

    /** The atomic reservation of one review today, then the check run in progress. */
    private fun withQuota(
        job: Job.Review,
        state: PullRequestState,
        pullRequest: PullRequestDetails,
        settings: ReviewSettings,
        issues: List<ConfigIssue>,
    ): Preparation {
        val reserved =
            usage.reserveReview(
                job.installationId,
                quota.dayKey(),
                quota.limits.reviewsPerInstallationPerDay,
            )
        if (!reserved) {
            refusal.notify(job, state, settings.language, QuotaReason.INSTALLATION_REVIEWS)
            return Preparation.Stopped(StopReason.QUOTA_REACHED)
        }
        val checkRunId =
            github.createCheckRun(
                job.installationId,
                job.repository,
                job.headSha,
                CheckRunState.InProgress,
                CheckRunTexts.inProgress(settings.language),
            )
        return Preparation.Ready(ReviewContext(job, pullRequest, settings, issues, state, checkRunId, clock.instant()))
    }

    private companion object {
        val SKIPS =
            mapOf(
                SilentSkip.DISABLED to StopReason.DISABLED_BY_SETTINGS,
                SilentSkip.DRAFT to StopReason.DRAFT,
                SilentSkip.BOT_AUTHOR to StopReason.BOT_AUTHOR,
            )
    }
}

/**
 * What a reached quota publishes: one comment per pull request and per UTC day, and
 * a neutral check run on the head, so that the author sees why there is no review.
 */
internal class QuotaRefusal(
    private val github: GitHubPort,
    private val pullRequests: PullRequestStateStore,
    private val quota: QuotaPolicy,
) {
    /** Completes [checkRunId] when the review had already started, or creates a completed check run. */
    fun notify(
        job: Job.Review,
        state: PullRequestState,
        language: ReviewLanguage,
        reason: QuotaReason,
        checkRunId: Long? = null,
    ) {
        val comment = QuotaNotice.comment(reason, language)
        if (quota.shouldPostNotice(state.lastQuotaNoticeDay)) {
            github.postComment(job.installationId, job.repository, job.pullRequest, comment)
            pullRequests.save(state.copy(lastQuotaNoticeDay = quota.today()))
        }
        val neutral = CheckRunState.Completed(CheckConclusion.NEUTRAL)
        val text = CheckRunText(QuotaNotice.checkRunTitle(language), comment)
        if (checkRunId == null) {
            github.createCheckRun(job.installationId, job.repository, job.headSha, neutral, text)
        } else {
            github.updateCheckRun(job.installationId, job.repository, checkRunId, neutral, text)
        }
    }
}
