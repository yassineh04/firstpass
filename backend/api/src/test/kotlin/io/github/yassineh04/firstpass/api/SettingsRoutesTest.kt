package io.github.yassineh04.firstpass.api

import io.github.yassineh04.firstpass.core.auth.GitHubUser
import io.github.yassineh04.firstpass.core.auth.RepoPermission
import io.github.yassineh04.firstpass.core.auth.Session
import io.github.yassineh04.firstpass.core.finding.Category
import io.github.yassineh04.firstpass.core.settings.ConfigProblem
import io.github.yassineh04.firstpass.core.settings.ReviewLanguage
import io.github.yassineh04.firstpass.core.settings.SettingsOverrides
import io.github.yassineh04.firstpass.core.store.FileIssue
import io.github.yassineh04.firstpass.core.store.FileSettingsSnapshot
import io.github.yassineh04.firstpass.core.store.InstallationRecord
import io.github.yassineh04.firstpass.core.store.RepositoryRecord
import io.github.yassineh04.firstpass.core.store.SavedSettings
import io.github.yassineh04.firstpass.core.webhook.RepositoryRef
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import tools.jackson.databind.JsonNode
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

class SettingsRoutesTest : ApiTest() {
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
    fun `shows a reader every setting with its source, the saved settings and the copy of the file`() {
        repositorySettings.saved[9] =
            SavedSettings(
                SettingsOverrides(maxComments = 4, language = ReviewLanguage.FR),
                updatedBy = "hubot",
                updatedAt = Instant.parse("2026-12-10T09:00:00Z"),
            )
        repositorySettings.files[9] =
            FileSettingsSnapshot(
                ref = "main",
                readAt = Instant.parse("2026-12-11T08:00:00Z"),
                overrides = SettingsOverrides(language = ReviewLanguage.EN),
                issues = listOf(FileIssue("colour", ConfigProblem.UNKNOWN_SETTING)),
            )

        val response = call(get("/api/v1/repos/9/settings"))

        response.status shouldBe 200
        val view = body(response.contentAsString)
        view.path("repository").path("fullName").asString() shouldBe "octo/docs"
        view.path("repository").path("permission").asString() shouldBe "READ"
        view.path("settings").size() shouldBe 14
        setting(view, "language") shouldBe ("\"en\"" to "FILE")
        setting(view, "max_comments") shouldBe ("4" to "DASHBOARD")
        setting(view, "provider") shouldBe ("\"auto\"" to "DEFAULT")
        setting(view, "exclude") shouldBe ("[]" to "DEFAULT")
        view.path("dashboard").toString() shouldBe """{"language":"fr","max_comments":4}"""
        view.path("updatedBy").asString() shouldBe "hubot"
        view.path("updatedAt").asString() shouldBe "2026-12-10T09:00:00Z"
        view.path("file").let {
            it.path("ref").asString() shouldBe "main"
            it.path("readAt").asString() shouldBe "2026-12-11T08:00:00Z"
            it.path("found").asBoolean() shouldBe true
            it.path("settings").toString() shouldBe """{"language":"en"}"""
            it.path("issues").toString() shouldBe """[{"setting":"colour","problem":"UNKNOWN_SETTING"}]"""
        }
    }

    @Test
    fun `shows the defaults before any save or review, and hides the repositories out of reach`() {
        val view = body(call(get("/api/v1/repos/7/settings")).contentAsString)

        val sources = view.path("settings").values().map { it.path("source").asString() }
        sources.toSet() shouldBe setOf("DEFAULT")
        view.path("dashboard").toString() shouldBe "{}"
        view.path("updatedBy").isNull shouldBe true
        view.path("file").isNull shouldBe true
        problem(call(get("/api/v1/repos/10/settings")), 404, "not_found")
        problem(call(get("/api/v1/repos/99/settings")), 404, "not_found")
        problem(call(get("/api/v1/repos/abc/settings")), 400, "bad_request")
    }

    @Test
    fun `tells the form what the dashboard accepts for each setting, and which one it does not set`() {
        val view = body(call(get("/api/v1/repos/9/settings")).contentAsString)

        expected(view, "enabled").isNull shouldBe true
        expected(view, "language").toString() shouldBe
            """{"kind":"one_of","values":["en","fr"],"min":null,"max":null,"maxLength":null,"maxItems":null}"""
        expected(view, "max_changed_lines").let {
            it.path("kind").asString() shouldBe "whole_number"
            it.path("min").asInt() shouldBe 1
        }
        expected(view, "focus").path("kind").asString() shouldBe "list_of"
        expected(view, "suggestions").path("kind").asString() shouldBe "true_or_false"
        expected(view, "instructions").let {
            it.path("kind").asString() shouldBe "text"
            it.path("maxLength").asInt() shouldBe 1000
        }
        expected(view, "include").let {
            it.path("kind").asString() shouldBe "patterns"
            it.path("maxLength").asInt() shouldBe 200
            it.path("maxItems").asInt() shouldBe 50
        }
    }

    @Test
    fun `lets an admin replace the settings by the keys and values of the file`() {
        val before = Instant.now().truncatedTo(ChronoUnit.MILLIS)

        val saved = save(7, """{"language": "FR", "focus": ["security", "bugs"], "exclude": "docs/**"}""")

        saved.status shouldBe 200
        val view = body(saved.contentAsString)
        view.path("dashboard").toString() shouldBe
            """{"language":"fr","focus":["bug","security"],"exclude":["docs/**"]}"""
        view.path("updatedBy").asString() shouldBe "octocat"
        Instant.parse(view.path("updatedAt").asString()).isBefore(before) shouldBe false
        setting(view, "language") shouldBe ("\"fr\"" to "DASHBOARD")
        repositorySettings.saved.getValue(7).overrides shouldBe
            SettingsOverrides(
                language = ReviewLanguage.FR,
                focus = setOf(Category.SECURITY, Category.BUG),
                exclude = listOf("docs/**"),
            )

        save(7, "{}").status shouldBe 200

        repositorySettings.saved.getValue(7).overrides shouldBe SettingsOverrides()
    }

    @Test
    fun `refuses wrong settings with every error and what each setting accepts, and saves nothing`() {
        val refused = save(7, """{"max_comments": 51, "colour": "blue", "enabled": false, "language": 3}""")

        problem(refused, 400, "invalid_settings")
        val errors = body(refused.contentAsString).path("errors")
        errors.values().map { it.path("setting").asString() to it.path("problem").asString() } shouldContainExactly
            listOf(
                "enabled" to "UNKNOWN_SETTING",
                "max_comments" to "INVALID_VALUE",
                "colour" to "UNKNOWN_SETTING",
                "language" to "INVALID_VALUE",
            )
        errors[1].path("expected").toString() shouldBe
            """{"kind":"whole_number","values":null,"min":0,"max":50,"maxLength":null,"maxItems":null}"""
        errors[2].path("expected").isNull shouldBe true
        errors[3].path("expected").path("values").toString() shouldBe """["en","fr"]"""
        problem(save(7, """{"max_comments": 3.0}"""), 400, "invalid_settings")
        repositorySettings.saved.shouldBeEmpty()
    }

    @Test
    fun `refuses a reader, a body that is not an object, and every request without a token`() {
        problem(save(9, """{"language": "fr"}"""), 403, "forbidden")
        problem(save(10, """{"language": "fr"}"""), 404, "not_found")
        problem(save(7, "[1, 2]"), 400, "bad_request")
        problem(save(7, "\"fr\""), 400, "bad_request")
        repositorySettings.saved.shouldBeEmpty()

        problem(mvc.perform(get("/api/v1/repos/7/settings")).andReturn().response, 401, "unauthenticated")
        val anonymous = put("/api/v1/repos/7/settings").contentType(MediaType.APPLICATION_JSON).content("{}")
        problem(mvc.perform(anonymous).andReturn().response, 401, "unauthenticated")
    }

    /** The value of one setting, as JSON, and its source. */
    private fun setting(
        view: JsonNode,
        key: String,
    ): Pair<String, String> {
        val entry = view.path("settings").values().single { it.path("key").asString() == key }
        return entry.path("value").toString() to entry.path("source").asString()
    }

    /** What the dashboard accepts for one setting. */
    private fun expected(
        view: JsonNode,
        key: String,
    ): JsonNode =
        view
            .path("settings")
            .values()
            .single { it.path("key").asString() == key }
            .path("expected")

    private fun call(request: MockHttpServletRequestBuilder): MockHttpServletResponse =
        mvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer $token")).andReturn().response

    private fun save(
        repoId: Long,
        content: String,
    ) = call(put("/api/v1/repos/$repoId/settings").contentType(MediaType.APPLICATION_JSON).content(content))
}
