package io.github.yassineh04.firstpass.core.store

import io.github.yassineh04.firstpass.core.finding.Feedback
import io.github.yassineh04.firstpass.core.finding.Finding
import io.github.yassineh04.firstpass.core.review.ProviderUsage
import io.github.yassineh04.firstpass.core.webhook.RepositoryRef
import io.github.yassineh04.firstpass.core.webhook.ReviewTrigger
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** An installation of the app on an account. */
data class InstallationRecord(
    val installationId: Long,
    val accountLogin: String,
    val accountType: String,
    val suspended: Boolean,
)

/**
 * A repository an installation may read. A private repository is created disabled; only an admin's
 * recorded consent ([consentAt], given by the GitHub user [consentBy]) lets it be reviewed.
 */
data class RepositoryRecord(
    val installationId: Long,
    val repository: RepositoryRef,
    val enabled: Boolean,
    val consentAt: Instant?,
    val consentBy: String? = null,
) {
    val reviewable: Boolean get() = enabled && (!repository.private || consentAt != null)
}

/** What FirstPass remembers about one pull request between jobs. */
data class PullRequestState(
    val repoId: Long,
    val number: Int,
    val lastReviewedSha: String? = null,
    val paused: Boolean = false,
    val fingerprints: Set<String> = emptySet(),
    val lastQuotaNoticeDay: LocalDate? = null,
    val tooLargeNoticePosted: Boolean = false,
    val closedAt: Instant? = null,
)

interface InstallationStore {
    fun installation(installationId: Long): InstallationRecord?

    fun repository(
        installationId: Long,
        repoId: Long,
    ): RepositoryRecord?

    /** Every repository recorded for [installationId]. */
    fun repositories(installationId: Long): List<RepositoryRecord>

    /** Creates or replaces the installation itself; its repositories are left as they are. */
    fun saveInstallation(installation: InstallationRecord)

    /** Records [repository] unless it is already known, so that a recorded consent is never lost. False when known. */
    fun addRepository(repository: RepositoryRecord): Boolean

    /**
     * Deletes the repository and everything stored about it: dashboard settings, pull request
     * states, review runs and their findings, daily counters. Nothing happens for an unknown repository.
     */
    fun purgeRepository(
        installationId: Long,
        repoId: Long,
    )

    /** Deletes the installation itself; its repositories are purged one by one with [purgeRepository]. */
    fun deleteInstallation(installationId: Long)
}

interface PullRequestStateStore {
    fun state(
        repoId: Long,
        number: Int,
    ): PullRequestState?

    fun save(state: PullRequestState)
}

interface UsageStore {
    /** Counts one review of [installationId] on [day] if fewer than [limit] were counted; false otherwise. Atomic. */
    fun reserveReview(
        installationId: Long,
        day: String,
        limit: Int,
    ): Boolean

    /** Model calls made on [day] by every installation. */
    fun globalLlmCalls(day: String): Int

    /** Tokens (input and output) each provider used on [day], by provider name. */
    fun providerTokens(day: String): Map<String, Int>

    /** Adds the calls and tokens of one review to the counters of [day]. */
    fun addConsumption(
        installationId: Long,
        day: String,
        usage: List<ProviderUsage>,
    )
}

/** How a review job ended, once its check run existed. */
enum class RunStatus {
    PUBLISHED,
    NOTHING_NEW,
    PUBLISH_REJECTED,
    UNAVAILABLE,
    QUOTA_REACHED,
    OUTDATED,
}

/**
 * One review run. Its id is the delivery id and its place in the history the
 * time the webhook was received ([receivedAt]): both stay the same when the job is replayed, so a
 * replayed job overwrites its run instead of adding one.
 */
data class ReviewRunRecord(
    val runId: String,
    val repoId: Long,
    val pullRequest: Int,
    val headSha: String,
    val trigger: ReviewTrigger,
    val status: RunStatus,
    val receivedAt: Instant,
    val startedAt: Instant,
    val durationMs: Long,
    val usage: List<ProviderUsage>,
    val filesReviewed: Int,
    val filesSkipped: Int,
    val findingsPosted: Int,
    val findingsSummarized: Int,
) {
    /** The UTC day the review started: the day of the counters it and its feedback are added to. */
    val day: LocalDate get() = LocalDate.ofInstant(startedAt, ZoneOffset.UTC)
}

/**
 * A published finding, inline or in the summary. An inline finding has the id and the address of
 * its comment on GitHub when GitHub listed it, and the [feedback] people gave it.
 */
data class FindingRecord(
    val runId: String,
    val index: Int,
    val finding: Finding,
    val inline: Boolean,
    val commentId: Long? = null,
    val commentUrl: String? = null,
    val feedback: Feedback = Feedback.NONE,
)

fun interface ReviewRunStore {
    fun save(
        run: ReviewRunRecord,
        findings: List<FindingRecord>,
    )
}

/** An inline comment FirstPass published, where its feedback is kept, and the day its review was counted on. */
data class CommentedFinding(
    val runId: String,
    val index: Int,
    val commentId: Long,
    val reviewDay: LocalDate,
    val feedback: Feedback,
)

/** The feedback of the findings published as inline comments. */
interface FeedbackStore {
    /** The findings of every review of the pull request whose inline comment GitHub gave an id to. */
    fun commentedFindings(
        repoId: Long,
        number: Int,
    ): List<CommentedFinding>

    /** Records [to] as the feedback of the finding only if it still has [from]: false when it no longer does. */
    fun recordFeedback(
        runId: String,
        index: Int,
        from: Feedback,
        to: Feedback,
    ): Boolean
}
