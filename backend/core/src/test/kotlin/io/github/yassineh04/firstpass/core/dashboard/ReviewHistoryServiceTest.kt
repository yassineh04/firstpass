package io.github.yassineh04.firstpass.core.dashboard

import io.github.yassineh04.firstpass.core.auth.GitHubUser
import io.github.yassineh04.firstpass.core.auth.RepoPermission
import io.github.yassineh04.firstpass.core.auth.Session
import io.github.yassineh04.firstpass.core.finding.Category
import io.github.yassineh04.firstpass.core.finding.Feedback
import io.github.yassineh04.firstpass.core.finding.Finding
import io.github.yassineh04.firstpass.core.finding.Severity
import io.github.yassineh04.firstpass.core.store.FindingRecord
import io.github.yassineh04.firstpass.core.store.RepositoryRecord
import io.github.yassineh04.firstpass.core.store.ReviewRunRecord
import io.github.yassineh04.firstpass.core.store.RunStatus
import io.github.yassineh04.firstpass.core.webhook.RepositoryRef
import io.github.yassineh04.firstpass.core.webhook.ReviewTrigger
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import org.junit.jupiter.api.Test
import java.time.Instant

class ReviewHistoryServiceTest {
    private val t0 = Instant.parse("2026-12-11T10:00:00Z")
    private val repositories = MemoryDashboardStore()
    private val history = MemoryReviewHistoryStore()
    private val service = ReviewHistoryService(repositories, history)

    private val app = RepositoryRef(7, "octo/app", private = false)
    private val docs = RepositoryRef(9, "octo/docs", private = false)
    private val hidden = RepositoryRef(10, "octo/hidden", private = false)
    private val elsewhere = RepositoryRef(11, "other/tool", private = false)

    /** octocat in installation 42: admin of 7, reader of 9, nothing on 10; 11 is in installation 43. */
    private val session =
        Session(
            id = "session-1",
            user = GitHubUser(5, "octocat", null),
            installationIds = setOf(42),
            repoPermissions =
                mapOf(7L to RepoPermission.ADMIN, 9L to RepoPermission.READ, 11L to RepoPermission.ADMIN),
            expiresAt = t0.plusSeconds(3600),
        )

    init {
        listOf(app, docs, hidden).forEach {
            repositories.add(RepositoryRecord(42, it, enabled = true, consentAt = null))
        }
        repositories.add(RepositoryRecord(43, elsewhere, enabled = true, consentAt = null))
    }

    @Test
    fun `lists the reviews of a repository newest first, 20 at a time, with the cursor of the next page`() {
        val runs = (0 until 25).map { run("run-$it", repoId = 7, receivedAt = t0.plusSeconds(it.toLong())) }
        history.runs += runs + run("other", repoId = 9, receivedAt = t0.plusSeconds(99))

        val first = service.page(session, repoId = 7, cursor = null).shouldBeInstanceOf<HistoryPage.Found>()

        first.repository shouldBe DashboardRepository(RepositoryRecord(42, app, true, null), RepoPermission.ADMIN)
        first.runs.map { it.run.runId } shouldContainExactly (24 downTo 5).map { "run-$it" }
        first.runs.first().pullRequestUrl shouldBe "https://github.com/octo/app/pull/3"
        history.limits shouldContainExactly listOf(20)

        val second = service.page(session, repoId = 7, cursor = first.next.shouldNotBeNull())

        second.shouldBeInstanceOf<HistoryPage.Found>().runs.map { it.run.runId } shouldContainExactly
            (4 downTo 0).map { "run-$it" }
        second.next.shouldBeNull()
    }

    @Test
    fun `refuses a cursor it did not write, once the repository is in reach`() {
        service.page(session, repoId = 7, cursor = "not-a-cursor") shouldBe HistoryPage.InvalidCursor
        service.page(session, repoId = 10, cursor = "not-a-cursor") shouldBe HistoryPage.NotFound
        history.limits.shouldBeEmpty()
    }

    @Test
    fun `hides the reviews of a repository the user cannot see, unknown to FirstPass, or in another installation`() {
        service.page(session, repoId = 10, cursor = null) shouldBe HistoryPage.NotFound
        service.page(session, repoId = 12, cursor = null) shouldBe HistoryPage.NotFound
        service.page(session, repoId = 11, cursor = null) shouldBe HistoryPage.NotFound
        history.limits.shouldBeEmpty()
    }

    @Test
    fun `shows a reader a review with its findings and their links to the reviewed commit`() {
        val run = run("run-9", repoId = 9, receivedAt = t0)
        history.runs += run
        history.findings["run-9"] =
            listOf(finding("run-9", 0, startLine = 10, line = 12), finding("run-9", 1, startLine = null, line = 30))

        val detail = service.detail(session, "run-9").shouldNotBeNull()

        detail.repository.permission shouldBe RepoPermission.READ
        detail.run shouldBe LinkedRun(run, "https://github.com/octo/docs/pull/3")
        detail.findings.map { it.url } shouldContainExactly
            listOf(
                "https://github.com/octo/docs/blob/head1/src/App.kt#L10",
                "https://github.com/octo/docs/blob/head1/src/App.kt#L30",
            )
        detail.findings.map { it.record } shouldBe history.findings.getValue("run-9")
        detail.findings.map { it.commentUrl } shouldContainExactly listOf(null, null)
    }

    @Test
    fun `links each finding to its comment on GitHub, and never to an address elsewhere`() {
        history.runs += run("run-9", repoId = 9, receivedAt = t0)
        history.findings["run-9"] =
            listOf(
                finding(
                    "run-9",
                    0,
                    startLine = null,
                    line = 1,
                    comment = "https://github.com/octo/docs/pull/3#discussion_r900",
                ),
                finding("run-9", 1, startLine = null, line = 2, comment = "javascript:alert(1)"),
                finding("run-9", 2, startLine = null, line = 3, comment = null),
            )

        val detail = service.detail(session, "run-9").shouldNotBeNull()

        detail.findings.map { it.commentUrl } shouldContainExactly
            listOf("https://github.com/octo/docs/pull/3#discussion_r900", null, null)
        detail.findings.map { it.record.feedback } shouldContainExactly
            listOf(Feedback.ACCEPTED, Feedback.ACCEPTED, Feedback.NONE)
    }

    @Test
    fun `hides a review out of reach or unknown, and never reads its findings`() {
        history.runs += run("run-11", repoId = 11, receivedAt = t0)
        history.runs += run("run-10", repoId = 10, receivedAt = t0)
        history.findings["run-11"] = listOf(finding("run-11", 0, startLine = null, line = 1))

        service.detail(session, "run-11").shouldBeNull()
        service.detail(session, "run-10").shouldBeNull()
        service.detail(session, "unknown").shouldBeNull()
        service.detail(session, "../run-11").shouldBeNull()

        history.lookups shouldContainExactly listOf("run-11", "run-10", "unknown")
        history.findingReads.shouldBeEmpty()
    }

    private fun run(
        runId: String,
        repoId: Long,
        receivedAt: Instant,
    ) = ReviewRunRecord(
        runId = runId,
        repoId = repoId,
        pullRequest = 3,
        headSha = "head1",
        trigger = ReviewTrigger.OPENED,
        status = RunStatus.PUBLISHED,
        receivedAt = receivedAt,
        startedAt = receivedAt.plusSeconds(1),
        durationMs = 9_000,
        usage = emptyList(),
        filesReviewed = 2,
        filesSkipped = 0,
        findingsPosted = 1,
        findingsSummarized = 0,
    )

    private fun finding(
        runId: String,
        index: Int,
        startLine: Int?,
        line: Int,
        comment: String? = null,
    ) = FindingRecord(
        runId,
        index,
        Finding("src/App.kt", startLine, line, Severity.MAJOR, Category.BUG, "Title", "Body", null, 0.9, "f$index"),
        inline = true,
        commentId = comment?.let { 900L + index },
        commentUrl = comment,
        feedback = if (comment != null) Feedback.ACCEPTED else Feedback.NONE,
    )
}
