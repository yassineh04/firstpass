package io.github.yassineh04.firstpass.core.dashboard

import io.github.yassineh04.firstpass.core.auth.GitHubUser
import io.github.yassineh04.firstpass.core.auth.RepoPermission
import io.github.yassineh04.firstpass.core.auth.Session
import io.github.yassineh04.firstpass.core.settings.ConfigIssue
import io.github.yassineh04.firstpass.core.settings.ConfigProblem
import io.github.yassineh04.firstpass.core.settings.EffectiveSettings
import io.github.yassineh04.firstpass.core.settings.Expectation
import io.github.yassineh04.firstpass.core.settings.ReviewLanguage
import io.github.yassineh04.firstpass.core.settings.SettingSource
import io.github.yassineh04.firstpass.core.settings.SettingsOverrides
import io.github.yassineh04.firstpass.core.store.FileSettingsSnapshot
import io.github.yassineh04.firstpass.core.store.RepositoryRecord
import io.github.yassineh04.firstpass.core.store.SavedSettings
import io.github.yassineh04.firstpass.core.webhook.RepositoryRef
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class SettingsServiceTest {
    private val now = Instant.parse("2026-12-11T15:00:00.123456Z")
    private val repositories = MemoryDashboardStore()
    private val settings = MemorySettingsEditorStore()
    private val service = SettingsService(repositories, settings, Clock.fixed(now, ZoneOffset.UTC))

    private val app = RepositoryRef(7, "octo/app", private = false)
    private val docs = RepositoryRef(9, "octo/docs", private = false)
    private val elsewhere = RepositoryRef(11, "other/tool", private = false)

    /** octocat can reach installation 42 only: admin of 7, reader of 9, admin of 11 in installation 43. */
    private val session =
        Session(
            id = "session-1",
            user = GitHubUser(5, "octocat", null),
            installationIds = setOf(42),
            repoPermissions = mapOf(7L to RepoPermission.ADMIN, 9L to RepoPermission.READ, 11L to RepoPermission.ADMIN),
            expiresAt = now.plusSeconds(3600),
        )

    init {
        repositories.add(record(42, app))
        repositories.add(record(42, docs))
        repositories.add(record(43, elsewhere))
    }

    @Test
    fun `shows a reader the effective settings with their source, the saved ones and the copy of the file`() {
        val saved =
            SavedSettings(
                SettingsOverrides(maxComments = 4, language = ReviewLanguage.FR),
                updatedBy = "hubot",
                updatedAt = Instant.parse("2026-12-10T09:00:00Z"),
            )
        val file =
            FileSettingsSnapshot(
                ref = "main",
                readAt = Instant.parse("2026-12-11T08:00:00Z"),
                overrides = SettingsOverrides(language = ReviewLanguage.EN),
                issues = emptyList(),
            )
        settings.saved[9] = saved
        settings.files[9] = file

        val view = service.view(session, repoId = 9)

        view shouldBe
            RepositorySettings(
                DashboardRepository(record(42, docs), RepoPermission.READ),
                EffectiveSettings.explain(saved.overrides, file.overrides),
                saved,
                file,
            )
        view?.effective?.single { it.key == "language" }?.source shouldBe SettingSource.FILE
        view?.effective?.single { it.key == "max_comments" }?.source shouldBe SettingSource.DASHBOARD
    }

    @Test
    fun `shows the defaults of a repository with no saved settings and no review yet`() {
        val view = service.view(session, repoId = 7)

        view?.dashboard.shouldBeNull()
        view?.file.shouldBeNull()
        view?.effective shouldBe EffectiveSettings.explain(dashboard = null, file = null)
    }

    @Test
    fun `hides the settings of a repository the user cannot see, unknown to FirstPass, or in another installation`() {
        service.view(session.copy(repoPermissions = emptyMap()), repoId = 7).shouldBeNull()
        service.view(session.copy(repoPermissions = mapOf(12L to RepoPermission.ADMIN)), repoId = 12).shouldBeNull()
        service.view(session, repoId = 11).shouldBeNull()
    }

    @Test
    fun `replaces the saved settings with the admin's, and records who saved them and when`() {
        val previous = SettingsOverrides(exclude = listOf("docs/**"), maxComments = 4)
        settings.saved[7] = SavedSettings(previous, updatedBy = "hubot", updatedAt = now.minusSeconds(60))

        val change = service.update(session, repoId = 7, mapOf("language" to "fr", "max_comments" to 3))

        val saved =
            SavedSettings(
                SettingsOverrides(language = ReviewLanguage.FR, maxComments = 3),
                updatedBy = "octocat",
                updatedAt = Instant.parse("2026-12-11T15:00:00.123Z"),
            )
        settings.saved[7] shouldBe saved
        change shouldBe
            SettingsChange.Changed(
                RepositorySettings(
                    DashboardRepository(record(42, app), RepoPermission.ADMIN),
                    EffectiveSettings.explain(saved.overrides, file = null),
                    saved,
                    file = null,
                ),
            )
    }

    @Test
    fun `refuses wrong settings, a user who is not admin and a repository out of reach, and saves nothing`() {
        service.update(session, repoId = 7, mapOf("max_comments" to 51)) shouldBe
            SettingsChange.Invalid(
                listOf(ConfigIssue("max_comments", ConfigProblem.INVALID_VALUE, Expectation.WholeNumber(0..50))),
            )
        service.update(session, repoId = 9, mapOf("language" to "fr")) shouldBe SettingsChange.Forbidden
        service.update(session, repoId = 9, mapOf("max_comments" to 51)) shouldBe SettingsChange.Forbidden
        service.update(session, repoId = 11, emptyMap()) shouldBe SettingsChange.NotFound
        service.update(session, repoId = 10, emptyMap()) shouldBe SettingsChange.NotFound

        settings.saved.shouldBeEmpty()
    }

    private fun record(
        installationId: Long,
        repository: RepositoryRef,
    ) = RepositoryRecord(installationId, repository, enabled = true, consentAt = null)
}
