package io.github.yassineh04.firstpass.api

import io.github.yassineh04.firstpass.core.auth.GitHubUser
import io.github.yassineh04.firstpass.core.auth.RepoPermission
import io.github.yassineh04.firstpass.core.auth.Session
import io.github.yassineh04.firstpass.core.finding.Category
import io.github.yassineh04.firstpass.core.finding.Feedback
import io.github.yassineh04.firstpass.core.finding.Finding
import io.github.yassineh04.firstpass.core.finding.Severity
import io.github.yassineh04.firstpass.core.review.ProviderUsage
import io.github.yassineh04.firstpass.core.store.FindingRecord
import io.github.yassineh04.firstpass.core.store.InstallationRecord
import io.github.yassineh04.firstpass.core.store.RepositoryRecord
import io.github.yassineh04.firstpass.core.store.ReviewRunRecord
import io.github.yassineh04.firstpass.core.store.RunStatus
import io.github.yassineh04.firstpass.core.webhook.RepositoryRef
import io.github.yassineh04.firstpass.core.webhook.ReviewTrigger
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.http.HttpHeaders
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import java.time.Instant
import java.util.UUID

class ReviewRoutesTest : ApiTest() {
    private val t0 = Instant.parse("2026-12-11T10:00:00Z")
    private val app = RepositoryRef(7, "octo/app", private = false)
    private val docs = RepositoryRef(9, "octo/docs", private = false)
    private val hidden = RepositoryRef(10, "octo/hidden", private = false)

    /** octocat in installation 42: admin of octo/app, reader of octo/docs, nothing on octo/hidden. */
    private lateinit var token: String

    @BeforeEach
    fun record() {
        dashboard.installations[42] = InstallationRecord(42, "octo", "Organization", suspended = false)
        listOf(app, docs, hidden).forEach {
            dashboard.repositories[it.id] = RepositoryRecord(42, it, enabled = true, consentAt = null)
        }
        val session =
            Session(
                id = UUID.randomUUID().toString(),
                user = GitHubUser(5, "octocat", null),
                installationIds = setOf(42),
                repoPermissions = mapOf(7L to RepoPermission.ADMIN, 9L to RepoPermission.READ),
                expiresAt = Instant.now().plusSeconds(600),
            )
        token = tokenFor(session)
    }

    @Test
    fun `lists the reviews of a repository newest first, with the link to each pull request and the next page`() {
        history.runs += (0 until 21).map { run("run-$it", repoId = 9, receivedAt = t0.plusSeconds(it.toLong())) }

        val first = call(get("/api/v1/repos/9/reviews"))

        first.status shouldBe 200
        val page = body(first.contentAsString)
        page.path("repository").path("fullName").asString() shouldBe "octo/docs"
        page.path("reviews").size() shouldBe 20
        page.path("reviews")[0].let {
            it.path("runId").asString() shouldBe "run-20"
            it.path("pullRequest").asInt() shouldBe 3
            it.path("pullRequestUrl").asString() shouldBe "https://github.com/octo/docs/pull/3"
            it.path("trigger").asString() shouldBe "OPENED"
            it.path("status").asString() shouldBe "PUBLISHED"
            it.path("receivedAt").asString() shouldBe "2026-12-11T10:00:20Z"
            it.path("durationMs").asLong() shouldBe 9000
            it.path("providers").toString() shouldBe
                """[{"provider":"gemini","model":"model-a","calls":2,"tokensIn":3000,"tokensOut":400}]"""
        }
        val next = page.path("next").asString()

        val last = body(call(get("/api/v1/repos/9/reviews").param("cursor", next)).contentAsString)

        last.path("reviews").values().map { it.path("runId").asString() } shouldBe listOf("run-0")
        last.path("next").isNull shouldBe true
    }

    @Test
    fun `shows a review with its findings, the links to their lines and comments, and their feedback`() {
        history.runs += run("run-1", repoId = 7, receivedAt = t0)
        history.findings["run-1"] =
            listOf(
                finding(0, startLine = 10, line = 12, comment = "https://github.com/octo/app/pull/3#discussion_r900"),
                finding(1, startLine = null, line = 30, comment = null),
            )

        val response = call(get("/api/v1/reviews/run-1"))

        response.status shouldBe 200
        val detail = body(response.contentAsString)
        detail.path("repository").path("permission").asString() shouldBe "ADMIN"
        detail.path("review").path("runId").asString() shouldBe "run-1"
        detail.path("findings").size() shouldBe 2
        detail.path("findings")[0].let {
            it.path("index").asInt() shouldBe 0
            it.path("path").asString() shouldBe "src/App.kt"
            it.path("startLine").asInt() shouldBe 10
            it.path("line").asInt() shouldBe 12
            it.path("severity").asString() shouldBe "MAJOR"
            it.path("category").asString() shouldBe "BUG"
            it.path("suggestion").asString() shouldBe "val x = 1"
            it.path("inline").asBoolean() shouldBe true
            it.path("url").asString() shouldBe "https://github.com/octo/app/blob/head1/src/App.kt#L10"
            it.path("commentUrl").asString() shouldBe "https://github.com/octo/app/pull/3#discussion_r900"
            it.path("feedback").asString() shouldBe "REJECTED"
        }
        detail.path("findings")[1].let {
            it.path("url").asString() shouldBe "https://github.com/octo/app/blob/head1/src/App.kt#L30"
            it.path("commentUrl").isNull shouldBe true
            it.path("feedback").asString() shouldBe "NONE"
        }
    }

    @Test
    fun `hides the reviews out of reach, refuses a cursor the API did not give, and needs a token`() {
        history.runs += run("run-10", repoId = 10, receivedAt = t0)

        problem(call(get("/api/v1/repos/10/reviews")), 404, "not_found")
        problem(call(get("/api/v1/repos/99/reviews")), 404, "not_found")
        problem(call(get("/api/v1/repos/7/reviews").param("cursor", "not-a-cursor")), 400, "invalid_cursor")
        problem(call(get("/api/v1/reviews/run-10")), 404, "not_found")
        problem(call(get("/api/v1/reviews/unknown")), 404, "not_found")
        problem(call(get("/api/v1/reviews/run.10")), 404, "not_found")

        problem(mvc.perform(get("/api/v1/repos/7/reviews")).andReturn().response, 401, "unauthenticated")
        problem(mvc.perform(get("/api/v1/reviews/run-10")).andReturn().response, 401, "unauthenticated")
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
        usage = listOf(ProviderUsage("gemini", "model-a", 2, 3000, 400)),
        filesReviewed = 2,
        filesSkipped = 0,
        findingsPosted = 1,
        findingsSummarized = 0,
    )

    private fun finding(
        index: Int,
        startLine: Int?,
        line: Int,
        comment: String?,
    ) = FindingRecord(
        "run-1",
        index,
        Finding("src/App.kt", startLine, line, Severity.MAJOR, Category.BUG, "Title", "Body", "val x = 1", 0.9, "f"),
        inline = true,
        commentId = comment?.let { 900L },
        commentUrl = comment,
        feedback = if (comment != null) Feedback.REJECTED else Feedback.NONE,
    )

    private fun call(request: MockHttpServletRequestBuilder): MockHttpServletResponse =
        mvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer $token")).andReturn().response
}
