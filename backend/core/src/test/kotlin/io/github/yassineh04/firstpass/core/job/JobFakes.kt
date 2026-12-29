package io.github.yassineh04.firstpass.core.job

import io.github.yassineh04.firstpass.core.diff.DiffFile
import io.github.yassineh04.firstpass.core.finding.Feedback
import io.github.yassineh04.firstpass.core.github.CheckRunState
import io.github.yassineh04.firstpass.core.github.GitHubPort
import io.github.yassineh04.firstpass.core.github.InlineComment
import io.github.yassineh04.firstpass.core.github.PostedComment
import io.github.yassineh04.firstpass.core.github.PullRequestDetails
import io.github.yassineh04.firstpass.core.github.ReviewSubmission
import io.github.yassineh04.firstpass.core.publish.CheckRunText
import io.github.yassineh04.firstpass.core.review.ProviderUsage
import io.github.yassineh04.firstpass.core.settings.ParsedConfig
import io.github.yassineh04.firstpass.core.settings.SettingsOverrides
import io.github.yassineh04.firstpass.core.store.CommentedFinding
import io.github.yassineh04.firstpass.core.store.FeedbackStore
import io.github.yassineh04.firstpass.core.store.FileSettingsSnapshot
import io.github.yassineh04.firstpass.core.store.FindingRecord
import io.github.yassineh04.firstpass.core.store.InstallationRecord
import io.github.yassineh04.firstpass.core.store.InstallationStore
import io.github.yassineh04.firstpass.core.store.MetricsStore
import io.github.yassineh04.firstpass.core.store.PullRequestState
import io.github.yassineh04.firstpass.core.store.PullRequestStateStore
import io.github.yassineh04.firstpass.core.store.RepositoryRecord
import io.github.yassineh04.firstpass.core.store.RepositorySettingsStore
import io.github.yassineh04.firstpass.core.store.ReviewMetrics
import io.github.yassineh04.firstpass.core.store.ReviewRunRecord
import io.github.yassineh04.firstpass.core.store.ReviewRunStore
import io.github.yassineh04.firstpass.core.store.UsageStore
import io.github.yassineh04.firstpass.core.webhook.Job
import io.github.yassineh04.firstpass.core.webhook.PullRequestCommand
import io.github.yassineh04.firstpass.core.webhook.RepositoryRef
import io.github.yassineh04.firstpass.core.webhook.ReviewTrigger
import java.time.Instant

internal val SANDBOX = RepositoryRef(id = 7, fullName = "octo/sandbox", private = false)

/** When GitHub's webhook for the test jobs arrived: a little before the jobs run. */
internal val RECEIVED_AT: Instant = Instant.parse("2026-11-08T09:59:58.250Z")

internal fun commandJob(
    command: PullRequestCommand,
    author: String = "octocat",
) = Job.Command("delivery-9", RECEIVED_AT, installationId = 42, SANDBOX, pullRequest = 3, command, author)

internal fun reviewJob(
    headSha: String = "head1",
    trigger: ReviewTrigger = ReviewTrigger.OPENED,
) = Job.Review(
    "delivery-1",
    RECEIVED_AT,
    installationId = 42,
    SANDBOX,
    pullRequest = 3,
    headSha = headSha,
    baseSha = "base1",
    trigger,
)

internal fun pullRequestDetails(
    open: Boolean = true,
    draft: Boolean = false,
    authorLogin: String = "octocat",
    authorType: String = "User",
    additions: Int = 10,
    deletions: Int = 5,
    headSha: String = "head1",
) = PullRequestDetails(
    number = 3,
    title = "Add a user lookup",
    body = "Looks users up by id.",
    open = open,
    draft = draft,
    authorLogin = authorLogin,
    authorType = authorType,
    additions = additions,
    deletions = deletions,
    changedFiles = 2,
    headSha = headSha,
    baseRef = "main",
    baseSha = "base1",
)

internal data class CreatedCheckRun(
    val headSha: String,
    val state: CheckRunState,
    val text: CheckRunText,
)

/** A GitHub that answers from fields and records every call. */
internal class FakeGitHub : GitHubPort {
    var pullRequest = pullRequestDetails()
    var config: ParsedConfig? = null
    val calls = mutableListOf<String>()
    val checkRuns = mutableListOf<CreatedCheckRun>()
    val comments = mutableListOf<String>()
    private var nextCheckRunId = 100L

    override fun pullRequest(
        installationId: Long,
        repository: RepositoryRef,
        number: Int,
    ): PullRequestDetails = pullRequest.also { calls += "pullRequest" }

    override fun repositoryConfig(
        installationId: Long,
        repository: RepositoryRef,
        ref: String,
    ): ParsedConfig? = config.also { calls += "repositoryConfig:$ref" }

    override fun createCheckRun(
        installationId: Long,
        repository: RepositoryRef,
        headSha: String,
        state: CheckRunState,
        text: CheckRunText,
    ): Long {
        calls += "createCheckRun"
        checkRuns += CreatedCheckRun(headSha, state, text)
        return nextCheckRunId++
    }

    override fun postComment(
        installationId: Long,
        repository: RepositoryRef,
        number: Int,
        body: String,
    ) {
        calls += "postComment"
        comments += body
    }

    var files: List<DiffFile> = emptyList()
    val checkRunUpdates = mutableListOf<Pair<Long, CreatedCheckRun>>()
    val reviews = mutableListOf<ReviewSubmission>()

    /** What GitHub answers to each review submission in turn; accepted once the list runs out. */
    val reviewAnswers = ArrayDeque<Boolean>()

    /** The reviews GitHub accepted, by the id it gave them. */
    private val accepted = mutableMapOf<Long, ReviewSubmission>()
    private var nextReviewId = 500L

    /** What GitHub lists as the comments of a review: by default each comment sent, in order, with a new id. */
    var listComments: (List<InlineComment>) -> List<PostedComment> = { sent ->
        sent.mapIndexed { index, comment ->
            val id = FIRST_COMMENT_ID + index
            PostedComment(id, comment.path, comment.line, comment.startLine, comment.body, commentUrl(id))
        }
    }

    override fun pullRequestFiles(
        installationId: Long,
        repository: RepositoryRef,
        number: Int,
    ): List<DiffFile> = files.also { calls += "pullRequestFiles" }

    /** The GitHub users who may push to the repository. */
    var pushers = setOf("octocat")

    override fun canPush(
        installationId: Long,
        repository: RepositoryRef,
        login: String,
    ): Boolean = (login in pushers).also { calls += "canPush:$login" }

    /** What GitHub answers to a comparison with the last reviewed commit; null when it cannot compare. */
    var changes: List<DiffFile>? = null

    override fun changesSince(
        installationId: Long,
        repository: RepositoryRef,
        reviewedSha: String,
        headSha: String,
    ): List<DiffFile>? = changes.also { calls += "changesSince:$reviewedSha...$headSha" }

    override fun updateCheckRun(
        installationId: Long,
        repository: RepositoryRef,
        checkRunId: Long,
        state: CheckRunState,
        text: CheckRunText,
    ) {
        calls += "updateCheckRun"
        checkRunUpdates += checkRunId to CreatedCheckRun("", state, text)
    }

    override fun publishReview(
        installationId: Long,
        repository: RepositoryRef,
        number: Int,
        review: ReviewSubmission,
    ): Long? {
        calls += "publishReview"
        reviews += review
        if (reviewAnswers.removeFirstOrNull() == false) return null
        return nextReviewId++.also { accepted[it] = review }
    }

    override fun reviewComments(
        installationId: Long,
        repository: RepositoryRef,
        number: Int,
        reviewId: Long,
    ): List<PostedComment> {
        calls += "reviewComments:$reviewId"
        return listComments(accepted.getValue(reviewId).comments)
    }

    companion object {
        const val FIRST_COMMENT_ID = 900L

        fun commentUrl(id: Long) = "https://github.com/octo/sandbox/pull/3#discussion_r$id"
    }
}

/** Feedback added to the daily counters of [repoId] on [day]. */
internal data class AddedFeedback(
    val repoId: Long,
    val day: String,
    val accepted: Int,
    val rejected: Int,
)

/** Every store in memory, starting with an active installation and an enabled public repository. */
internal class MemoryStores :
    InstallationStore,
    PullRequestStateStore,
    RepositorySettingsStore,
    UsageStore,
    ReviewRunStore,
    MetricsStore,
    FeedbackStore {
    val installations = mutableMapOf(42L to InstallationRecord(42, "octo", "User", suspended = false))
    val repositories = mutableMapOf(7L to RepositoryRecord(42, SANDBOX, enabled = true, consentAt = null))
    val states = mutableMapOf<Pair<Long, Int>, PullRequestState>()
    val dashboardSettings = mutableMapOf<Long, SettingsOverrides>()
    val fileSettings = mutableMapOf<Long, FileSettingsSnapshot>()
    val reviewsByDay = mutableMapOf<Pair<Long, String>, Int>()

    override fun installation(installationId: Long) = installations[installationId]

    override fun repository(
        installationId: Long,
        repoId: Long,
    ) = repositories[repoId]?.takeIf { it.installationId == installationId }

    /** The repositories purged, in order. */
    val purged = mutableListOf<Long>()

    override fun repositories(installationId: Long) = repositories.values.filter { it.installationId == installationId }

    override fun saveInstallation(installation: InstallationRecord) {
        installations[installation.installationId] = installation
    }

    override fun addRepository(repository: RepositoryRecord): Boolean =
        repositories.putIfAbsent(repository.repository.id, repository) == null

    override fun purgeRepository(
        installationId: Long,
        repoId: Long,
    ) {
        if (repositories[repoId]?.installationId == installationId) repositories.remove(repoId)
        states.keys.removeIf { it.first == repoId }
        dashboardSettings.remove(repoId)
        fileSettings.remove(repoId)
        runs.removeIf { it.first.repoId == repoId }
        purged += repoId
    }

    override fun deleteInstallation(installationId: Long) {
        installations.remove(installationId)
    }

    override fun state(
        repoId: Long,
        number: Int,
    ) = states[repoId to number]

    override fun save(state: PullRequestState) {
        states[state.repoId to state.number] = state
    }

    override fun settings(repoId: Long) = dashboardSettings[repoId]

    override fun recordFile(
        repoId: Long,
        snapshot: FileSettingsSnapshot,
    ) {
        fileSettings[repoId] = snapshot
    }

    override fun reserveReview(
        installationId: Long,
        day: String,
        limit: Int,
    ): Boolean {
        val used = reviewsByDay[installationId to day] ?: 0
        if (used >= limit) return false
        reviewsByDay[installationId to day] = used + 1
        return true
    }

    val llmCallsByDay = mutableMapOf<String, Int>()
    val tokensByDay = mutableMapOf<String, Map<String, Int>>()
    val consumption = mutableListOf<Pair<String, List<ProviderUsage>>>()
    val runs = mutableListOf<Pair<ReviewRunRecord, List<FindingRecord>>>()

    /** The reviews added to the daily counters: repository, day and what each review adds. */
    val metrics = mutableListOf<Triple<Long, String, ReviewMetrics>>()

    override fun addReview(
        repoId: Long,
        day: String,
        review: ReviewMetrics,
    ) {
        metrics += Triple(repoId, day, review)
    }

    /** The feedback added to the daily counters, in order. */
    val feedbackCounts = mutableListOf<AddedFeedback>()

    override fun addFeedback(
        repoId: Long,
        day: String,
        accepted: Int,
        rejected: Int,
    ) {
        feedbackCounts += AddedFeedback(repoId, day, accepted, rejected)
    }

    /** The feedback recorded since the findings were saved, by run id and index. */
    val feedback = mutableMapOf<Pair<String, Int>, Feedback>()

    override fun commentedFindings(
        repoId: Long,
        number: Int,
    ) = runs
        .filter { (run, _) -> run.repoId == repoId && run.pullRequest == number }
        .flatMap { (run, findings) ->
            findings.mapNotNull { record ->
                record.commentId?.let {
                    CommentedFinding(run.runId, record.index, it, run.day, currentFeedback(record))
                }
            }
        }

    override fun recordFeedback(
        runId: String,
        index: Int,
        from: Feedback,
        to: Feedback,
    ): Boolean {
        val record = runs.flatMap { it.second }.single { it.runId == runId && it.index == index }
        if (currentFeedback(record) != from) return false
        feedback[runId to index] = to
        return true
    }

    private fun currentFeedback(record: FindingRecord) = feedback[record.runId to record.index] ?: record.feedback

    override fun globalLlmCalls(day: String) = llmCallsByDay[day] ?: 0

    override fun providerTokens(day: String) = tokensByDay[day] ?: emptyMap()

    override fun addConsumption(
        installationId: Long,
        day: String,
        usage: List<ProviderUsage>,
    ) {
        consumption += day to usage
    }

    override fun save(
        run: ReviewRunRecord,
        findings: List<FindingRecord>,
    ) {
        runs += run to findings
    }
}
