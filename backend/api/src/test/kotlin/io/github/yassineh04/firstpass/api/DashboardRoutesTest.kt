package io.github.yassineh04.firstpass.api

import io.github.yassineh04.firstpass.core.auth.GitHubUser
import io.github.yassineh04.firstpass.core.auth.RepoPermission
import io.github.yassineh04.firstpass.core.auth.Session
import io.github.yassineh04.firstpass.core.store.InstallationRecord
import io.github.yassineh04.firstpass.core.store.RepositoryRecord
import io.github.yassineh04.firstpass.core.webhook.RepositoryRef
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.UUID

class DashboardRoutesTest : ApiTest() {
    private val app = RepositoryRef(7, "octo/app", private = false)
    private val secret = RepositoryRef(8, "octo/secret", private = true)
    private val docs = RepositoryRef(9, "octo/docs", private = false)
    private val hidden = RepositoryRef(10, "octo/hidden", private = false)

    /** octocat in installation 42: admin of octo/app and octo/secret, reader of octo/docs, nothing on octo/hidden. */
    private lateinit var token: String

    @BeforeEach
    fun record() {
        dashboard.installations[42] = InstallationRecord(42, "octo", "Organization", suspended = false)
        dashboard.installations[43] = InstallationRecord(43, "other", "User", suspended = false)
        listOf(app, secret, docs, hidden).forEach {
            dashboard.repositories[it.id] = RepositoryRecord(42, it, enabled = !it.private, consentAt = null)
        }
        token =
            tokenFor(
                session(
                    installationIds = setOf(42, 44),
                    permissions =
                        mapOf(7L to RepoPermission.ADMIN, 8L to RepoPermission.ADMIN, 9L to RepoPermission.READ),
                ),
            )
    }

    @Test
    fun `lists the user's installations that FirstPass knows, and only the repositories they can see`() {
        val installations = call(get("/api/v1/installations"))

        installations.status shouldBe 200
        body(installations.contentAsString).let {
            it.size() shouldBe 1
            it[0].path("id").asLong() shouldBe 42
            it[0].path("account").asString() shouldBe "octo"
            it[0].path("accountType").asString() shouldBe "Organization"
            it[0].path("suspended").asBoolean() shouldBe false
        }

        val repositories = body(call(get("/api/v1/installations/42/repos")).contentAsString)
        repositories.values().map { it.path("fullName").asString() } shouldContainExactly
            listOf("octo/app", "octo/docs", "octo/secret")
        repositories.values().map { it.path("permission").asString() } shouldContainExactly
            listOf("ADMIN", "READ", "ADMIN")
        repositories[2].let {
            it.path("id").asLong() shouldBe 8
            it.path("installationId").asLong() shouldBe 42
            it.path("private").asBoolean() shouldBe true
            it.path("enabled").asBoolean() shouldBe false
            it.path("consent").isNull shouldBe true
        }
    }

    @Test
    fun `hides the installations of other users`() {
        problem(call(get("/api/v1/installations/43/repos")), 404, "not_found")
        problem(call(get("/api/v1/installations/abc/repos")), 400, "bad_request")
    }

    @Test
    fun `enables a private repository only with the admin's consent, and shows who consented and when`() {
        problem(update(8, """{"enabled": true}"""), 400, "consent_required")
        dashboard.repositories.getValue(8).enabled shouldBe false

        val before = Instant.now().truncatedTo(ChronoUnit.MILLIS)
        val enabled = update(8, """{"enabled": true, "consent": true}""")

        enabled.status shouldBe 200
        body(enabled.contentAsString).let {
            it.path("enabled").asBoolean() shouldBe true
            it.path("permission").asString() shouldBe "ADMIN"
            it.path("consent").path("by").asString() shouldBe "octocat"
            Instant.parse(it.path("consent").path("at").asString()).isBefore(before) shouldBe false
        }
        dashboard.repositories.getValue(8).let {
            it.consentBy shouldBe "octocat"
            it.reviewable shouldBe true
        }
    }

    @Test
    fun `lets an admin disable a public repository, and refuses everyone else`() {
        update(7, """{"enabled": false}""").status shouldBe 200
        dashboard.repositories.getValue(7).enabled shouldBe false

        problem(update(9, """{"enabled": false}"""), 403, "forbidden")
        problem(update(10, """{"enabled": false}"""), 404, "not_found")
        problem(update(99, """{"enabled": false}"""), 404, "not_found")
        dashboard.repositories.getValue(9).enabled shouldBe true
        dashboard.repositories.getValue(10).enabled shouldBe true
    }

    @Test
    fun `refuses a change without its status, and every route without a token`() {
        problem(update(7, "{}"), 400, "bad_request")
        problem(update(7, """{"enabled": "maybe"}"""), 400, "bad_request")
        dashboard.repositories.getValue(7).enabled shouldBe true

        problem(mvc.perform(get("/api/v1/installations")).andReturn().response, 401, "unauthenticated")
        problem(mvc.perform(get("/api/v1/usage")).andReturn().response, 401, "unauthenticated")
        val anonymous =
            patch("/api/v1/repos/7").contentType(MediaType.APPLICATION_JSON).content("""{"enabled": false}""")
        problem(mvc.perform(anonymous).andReturn().response, 401, "unauthenticated")
    }

    @Test
    fun `reports today's reviews of each installation against the daily limit`() {
        counts.reviews[42] = 3

        val usage = call(get("/api/v1/usage"))

        usage.status shouldBe 200
        val entry = body(usage.contentAsString).values().single()
        entry.path("installationId").asLong() shouldBe 42
        entry.path("account").asString() shouldBe "octo"
        entry.path("reviews").asInt() shouldBe 3
        entry.path("limit").asInt() shouldBe 20
        val resetsAt = Instant.parse(entry.path("resetsAt").asString())
        resetsAt.atOffset(ZoneOffset.UTC).toLocalTime().toSecondOfDay() shouldBe 0
        val untilReset = Duration.between(Instant.now(), resetsAt)
        untilReset.isNegative shouldBe false
        (untilReset <= Duration.ofDays(1)) shouldBe true
    }

    private fun session(
        installationIds: Set<Long>,
        permissions: Map<Long, RepoPermission>,
    ) = Session(
        id = UUID.randomUUID().toString(),
        user = GitHubUser(5, "octocat", null),
        installationIds = installationIds,
        repoPermissions = permissions,
        expiresAt = Instant.now().plusSeconds(600),
    )

    private fun call(request: MockHttpServletRequestBuilder): MockHttpServletResponse =
        mvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer $token")).andReturn().response

    private fun update(
        repoId: Long,
        content: String,
    ) = call(patch("/api/v1/repos/$repoId").contentType(MediaType.APPLICATION_JSON).content(content))
}
