package io.github.yassineh04.firstpass.core.dashboard

import io.github.yassineh04.firstpass.core.auth.Session
import io.github.yassineh04.firstpass.core.store.FindingRecord
import io.github.yassineh04.firstpass.core.store.ReviewRunRecord
import java.time.Instant
import java.util.Base64

/**
 * The place of a run in the history of its repository: the next page starts after it. The client
 * gets it as opaque text; any text FirstPass did not write is refused. A cursor only moves inside
 * the repository of the request, whose id comes from the path, never from the cursor.
 */
data class RunCursor(
    val receivedAt: Instant,
    val runId: String,
) {
    /** Base64url without padding, safe in a query string. */
    fun encode(): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString("${receivedAt.toEpochMilli()}:$runId".toByteArray())

    companion object {
        private const val MAX_LENGTH = 200
        private val RUN_ID = Regex("[A-Za-z0-9_-]{1,64}")
        private val LATEST: Instant = Instant.parse("9999-12-31T23:59:59.999Z")

        fun of(run: ReviewRunRecord) = RunCursor(run.receivedAt, run.runId)

        /** Null for any text [encode] did not produce. */
        fun decode(text: String): RunCursor? {
            val raw =
                text
                    .takeIf { it.length <= MAX_LENGTH }
                    ?.let { runCatching { String(Base64.getUrlDecoder().decode(it)) }.getOrNull() }
            val millis = raw?.substringBefore(':', "")?.toLongOrNull()?.takeIf { it in 0..LATEST.toEpochMilli() }
            val runId = raw?.substringAfter(':', "")?.takeIf(::isRunId)
            return if (millis != null && runId != null) RunCursor(Instant.ofEpochMilli(millis), runId) else null
        }

        /** Run ids are the ids of GitHub deliveries (GUIDs): letters, digits, `-` and `_`, 64 at most. */
        fun isRunId(text: String): Boolean = RUN_ID.matches(text)
    }
}

/** One page of runs, newest first; [next] is null on the last page. */
data class RunPage(
    val runs: List<ReviewRunRecord>,
    val next: RunCursor?,
)

/** The review runs the dashboard reads. Expired runs are never returned. */
interface ReviewHistoryStore {
    /**
     * At most [limit] runs of [repoId], newest first, starting after [after]. A full page may have
     * a [RunPage.next] cursor even when no run is left: the next page is then empty.
     */
    fun runs(
        repoId: Long,
        after: RunCursor?,
        limit: Int,
    ): RunPage

    /** The run of [runId], whatever its repository; null when it is unknown or expired. */
    fun run(runId: String): ReviewRunRecord?

    /** The findings of [runId], in their order in the review. */
    fun findings(runId: String): List<FindingRecord>
}

/** A run with the link to its pull request on GitHub. */
data class LinkedRun(
    val run: ReviewRunRecord,
    val pullRequestUrl: String,
)

/**
 * A finding with the link to its first line, in the file as it was at the reviewed commit, and the
 * link to its comment on the pull request when it was posted on a line and linked to it.
 */
data class LinkedFinding(
    val record: FindingRecord,
    val url: String,
    val commentUrl: String?,
)

/** The detail page of a review. */
data class ReviewDetail(
    val repository: DashboardRepository,
    val run: LinkedRun,
    val findings: List<LinkedFinding>,
)

/** The outcome of a history page asked from the dashboard. */
sealed interface HistoryPage {
    data class Found(
        val repository: DashboardRepository,
        val runs: List<LinkedRun>,
        /** The cursor of the next page, as the client sends it back; null on the last page. */
        val next: String?,
    ) : HistoryPage

    /** The user cannot see the repository, or FirstPass does not know it: the answer hides which. */
    data object NotFound : HistoryPage

    /** The cursor is not one FirstPass wrote. */
    data object InvalidCursor : HistoryPage
}

/**
 * The review history of the dashboard: anyone who sees a repository sees its
 * reviews, newest first, a page at a time, and the detail of each one with links to GitHub.
 */
class ReviewHistoryService(
    store: DashboardStore,
    private val history: ReviewHistoryStore,
) {
    private val access = RepositoryAccess(store)

    fun page(
        session: Session,
        repoId: Long,
        cursor: String?,
    ): HistoryPage {
        val repository = access.find(session, repoId)
        val after = cursor?.let(RunCursor::decode)
        return when {
            repository == null -> HistoryPage.NotFound
            cursor != null && after == null -> HistoryPage.InvalidCursor
            else -> found(repository, history.runs(repoId, after, PAGE_SIZE))
        }
    }

    /**
     * The review of [runId] with its findings; null when the user cannot see its repository, or the
     * review is unknown or expired. The findings are only read once access is granted.
     */
    fun detail(
        session: Session,
        runId: String,
    ): ReviewDetail? {
        val run = runId.takeIf(RunCursor::isRunId)?.let(history::run)
        val repository = run?.let { access.find(session, it.repoId) }
        return if (run != null && repository != null) describe(repository, run) else null
    }

    private fun describe(
        repository: DashboardRepository,
        run: ReviewRunRecord,
    ): ReviewDetail {
        val fullName = repository.record.repository.fullName
        val findings =
            history.findings(run.runId).map {
                val line = it.finding.startLine ?: it.finding.line
                LinkedFinding(
                    it,
                    GitHubLinks.line(fullName, run.headSha, it.finding.path, line),
                    GitHubLinks.onGitHub(it.commentUrl),
                )
            }
        return ReviewDetail(repository, linked(fullName, run), findings)
    }

    private fun found(
        repository: DashboardRepository,
        page: RunPage,
    ): HistoryPage.Found {
        val fullName = repository.record.repository.fullName
        return HistoryPage.Found(repository, page.runs.map { linked(fullName, it) }, page.next?.encode())
    }

    private fun linked(
        fullName: String,
        run: ReviewRunRecord,
    ) = LinkedRun(run, GitHubLinks.pullRequest(fullName, run.pullRequest))

    companion object {
        const val PAGE_SIZE = 20
    }
}
