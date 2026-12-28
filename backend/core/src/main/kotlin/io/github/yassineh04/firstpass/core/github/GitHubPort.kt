package io.github.yassineh04.firstpass.core.github

import io.github.yassineh04.firstpass.core.diff.DiffFile
import io.github.yassineh04.firstpass.core.finding.CommentSignals
import io.github.yassineh04.firstpass.core.publish.CheckRunText
import io.github.yassineh04.firstpass.core.review.PullRequestFacts
import io.github.yassineh04.firstpass.core.settings.ParsedConfig
import io.github.yassineh04.firstpass.core.webhook.RepositoryRef

/** A pull request as the REST API returns it, with what the review needs. */
data class PullRequestDetails(
    val number: Int,
    val title: String,
    val body: String?,
    val open: Boolean,
    val draft: Boolean,
    val authorLogin: String,
    val authorType: String,
    val additions: Int,
    val deletions: Int,
    val changedFiles: Int,
    val headSha: String,
    val baseRef: String,
    val baseSha: String,
) {
    fun facts(): PullRequestFacts = PullRequestFacts(draft, authorLogin, authorType, additions, deletions)
}

/** FirstPass never concludes a check run with failure: it never blocks a merge. */
enum class CheckConclusion {
    SUCCESS,
    NEUTRAL,
}

sealed interface CheckRunState {
    data object InProgress : CheckRunState

    data class Completed(
        val conclusion: CheckConclusion,
    ) : CheckRunState
}

/**
 * What the review needs from GitHub, for one installation. The github adapter gets and caches the
 * installation token itself: core never sees a token.
 */
interface GitHubPort {
    fun pullRequest(
        installationId: Long,
        repository: RepositoryRef,
        number: Int,
    ): PullRequestDetails

    /** `.firstpass.yml` on [ref] (the base branch), already read; null when the repository has none. */
    fun repositoryConfig(
        installationId: Long,
        repository: RepositoryRef,
        ref: String,
    ): ParsedConfig?

    /** Creates the FirstPass check run on [headSha] and returns its id. */
    fun createCheckRun(
        installationId: Long,
        repository: RepositoryRef,
        headSha: String,
        state: CheckRunState,
        text: CheckRunText,
    ): Long

    /** Whether the GitHub user [login] may push to the repository: admin, maintain or write. */
    fun canPush(
        installationId: Long,
        repository: RepositoryRef,
        login: String,
    ): Boolean

    /** A plain comment on the pull request conversation, for notices. */
    fun postComment(
        installationId: Long,
        repository: RepositoryRef,
        number: Int,
        body: String,
    )

    /** Every changed file of the pull request, with its patch when GitHub gives one. */
    fun pullRequestFiles(
        installationId: Long,
        repository: RepositoryRef,
        number: Int,
    ): List<DiffFile>

    /**
     * The files changed from [reviewedSha] to [headSha], when the head comes after the reviewed
     * commit in the history. Null when it does not (after a force-push, for example), when GitHub
     * cannot compare the two commits, or when its list may be incomplete: the caller then reviews
     * the whole pull request.
     */
    fun changesSince(
        installationId: Long,
        repository: RepositoryRef,
        reviewedSha: String,
        headSha: String,
    ): List<DiffFile>?

    fun updateCheckRun(
        installationId: Long,
        repository: RepositoryRef,
        checkRunId: Long,
        state: CheckRunState,
        text: CheckRunText,
    )

    /**
     * Publishes one review of type COMMENT, the only type FirstPass ever sends (ADR 0007): the port
     * has no way to approve or to request changes. The answer is the id of the review, or null when
     * GitHub refuses the inline comments (HTTP 422), so that the caller can publish again without them.
     */
    fun publishReview(
        installationId: Long,
        repository: RepositoryRef,
        number: Int,
        review: ReviewSubmission,
    ): Long?

    /** The inline comments of the review [reviewId], which GitHub does not return when it creates the review. */
    fun reviewComments(
        installationId: Long,
        repository: RepositoryRef,
        number: Int,
        reviewId: Long,
    ): List<PostedComment>
}

/**
 * An inline comment as GitHub keeps it: its id, its place ([line] is null once the code it was on
 * changed), its body and the address of its page.
 */
data class PostedComment(
    val id: Long,
    val path: String,
    val line: Int?,
    val startLine: Int?,
    val body: String,
    val url: String,
)

/** What people said of the inline comments of a pull request, read when it closes (ADR 0024). */
fun interface CommentFeedbackPort {
    /** The thumbs and the thread state of every inline comment of the pull request, by comment id. */
    fun commentSignals(
        installationId: Long,
        repository: RepositoryRef,
        number: Int,
    ): Map<Long, CommentSignals>
}

/** One inline comment on the new side of the diff; [startLine] is set for a comment on several lines. */
data class InlineComment(
    val path: String,
    val line: Int,
    val startLine: Int?,
    val body: String,
)

/** A review on [commitId], the head that was reviewed. */
data class ReviewSubmission(
    val commitId: String,
    val body: String,
    val comments: List<InlineComment>,
)
