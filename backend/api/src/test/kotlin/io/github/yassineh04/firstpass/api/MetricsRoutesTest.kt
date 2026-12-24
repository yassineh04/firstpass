package io.github.yassineh04.firstpass.api

import io.github.yassineh04.firstpass.core.auth.GitHubUser
import io.github.yassineh04.firstpass.core.auth.RepoPermission
import io.github.yassineh04.firstpass.core.auth.Session
import io.github.yassineh04.firstpass.core.finding.Category
import io.github.yassineh04.firstpass.core.finding.Severity
import io.github.yassineh04.firstpass.core.store.DailyMetrics
import io.github.yassineh04.firstpass.core.store.InstallationRecord
import io.github.yassineh04.firstpass.core.store.RepositoryRecord
import io.github.yassineh04.firstpass.core.webhook.RepositoryRef
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.http.HttpHeaders
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID

class MetricsRoutesTest : ApiTest() {
    private val app = RepositoryRef(7, "octo/app", private = false)
    private val hidden = RepositoryRef(10, "octo/hidden", private = false)
    private val today = LocalDate.now(ZoneOffset.UTC)

    /** octocat in installation 42 reads octo/app and sees nothing of octo/hidden. */
    private lateinit var token: String

    @BeforeEach
    fun record() {
        dashboard.installations[42] = InstallationRecord(42, "octo", "Organization", suspended = false)
        listOf(app, hidden).forEach {
            dashboard.repositories[it.id] = RepositoryRecord(42, it, enabled = true, consentAt = null)
        }
        val session =
            Session(
                id = UUID.randomUUID().toString(),
                user = GitHubUser(5, "octocat", null),
                installationIds = setOf(42),
                repoPermissions = mapOf(7L to RepoPermission.READ),
                expiresAt = Instant.now().plusSeconds(600),
            )
        token = tokenFor(session)
    }

    @Test
    fun `gives the counters of the last 30 UTC days, one entry per day, and their totals`() {
        metrics.days[7] =
            listOf(
                DailyMetrics(
                    today.minusDays(2),
                    reviews = 2,
                    durationMsTotal = 9_000,
                    findingsPosted = 3,
                    findingsSummarized = 1,
                    accepted = 1,
                    bySeverity = mapOf(Severity.MAJOR to 3, Severity.NIT to 1),
                    byCategory = mapOf(Category.BUG to 4),
                ),
            )

        val response = call(get("/api/v1/repos/7/metrics"))

        response.status shouldBe 200
        val body = body(response.contentAsString)
        body.path("repository").path("fullName").asString() shouldBe "octo/app"
        body.path("repository").path("permission").asString() shouldBe "READ"
        body.path("repository").path("installationId").asLong() shouldBe 42
        body.path("from").asString() shouldBe today.minusDays(29).toString()
        body.path("to").asString() shouldBe today.toString()
        body.path("days").size() shouldBe 30
        body.path("days")[27].toString() shouldBe
            """{"day":"${today.minusDays(2)}","reviews":2,"durationMsTotal":9000,"findingsPosted":3,""" +
            """"findingsSummarized":1,"accepted":1,"rejected":0}"""
        body.path("days")[0].path("reviews").asInt() shouldBe 0
        val totals = body.path("totals")
        totals.path("reviews").asInt() shouldBe 2
        totals.path("durationMsTotal").asLong() shouldBe 9000
        totals.path("accepted").asInt() shouldBe 1
        totals.path("bySeverity").toString() shouldBe
            """[{"severity":"CRITICAL","count":0},{"severity":"MAJOR","count":3},""" +
            """{"severity":"MINOR","count":0},{"severity":"NIT","count":1}]"""
        totals.path("byCategory").values().map { it.path("category").asString() } shouldBe
            Category.entries.map { it.name }
        totals.path("byCategory")[0].path("count").asInt() shouldBe 4
    }

    @Test
    fun `reads the number of days asked, from 1 to 120`() {
        body(call(get("/api/v1/repos/7/metrics").param("days", "7")).contentAsString).path("days").size() shouldBe 7
        body(call(get("/api/v1/repos/7/metrics").param("days", "120")).contentAsString).path("days").size() shouldBe 120
    }

    @Test
    fun `refuses another number of days, hides the repositories out of reach, and needs a token`() {
        problem(call(get("/api/v1/repos/7/metrics").param("days", "0")), 400, "invalid_days")
        problem(call(get("/api/v1/repos/7/metrics").param("days", "121")), 400, "invalid_days")
        problem(call(get("/api/v1/repos/7/metrics").param("days", "thirty")), 400, "bad_request")
        problem(call(get("/api/v1/repos/10/metrics")), 404, "not_found")
        problem(call(get("/api/v1/repos/99/metrics")), 404, "not_found")
        problem(mvc.perform(get("/api/v1/repos/7/metrics")).andReturn().response, 401, "unauthenticated")
    }

    private fun call(request: MockHttpServletRequestBuilder): MockHttpServletResponse =
        mvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer $token")).andReturn().response
}
