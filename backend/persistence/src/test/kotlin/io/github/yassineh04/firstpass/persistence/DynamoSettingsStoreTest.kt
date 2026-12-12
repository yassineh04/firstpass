package io.github.yassineh04.firstpass.persistence

import io.github.yassineh04.firstpass.core.diff.CommentOn
import io.github.yassineh04.firstpass.core.finding.Category
import io.github.yassineh04.firstpass.core.finding.Severity
import io.github.yassineh04.firstpass.core.settings.ConfigProblem
import io.github.yassineh04.firstpass.core.settings.ProviderPreference
import io.github.yassineh04.firstpass.core.settings.ReviewLanguage
import io.github.yassineh04.firstpass.core.settings.SettingsOverrides
import io.github.yassineh04.firstpass.core.store.FileIssue
import io.github.yassineh04.firstpass.core.store.FileSettingsSnapshot
import io.github.yassineh04.firstpass.core.store.SavedSettings
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.time.Instant

class DynamoSettingsStoreTest {
    private val store = DynamoSettingsStore(DynamoLocal.freshTable())
    private val savedAt = Instant.parse("2026-12-11T15:00:00.123Z")

    @Test
    fun `has no settings for a repository the dashboard never configured, nor a copy of its file before a review`() {
        store.settings(7).shouldBeNull()
        store.saved(7).shouldBeNull()
        store.fileSettings(7).shouldBeNull()
    }

    @Test
    fun `saves and reads back every dashboard setting, with who saved them and when`() {
        val settings =
            SettingsOverrides(
                enabled = false,
                include = listOf("src/**", "lib/**"),
                exclude = emptyList(),
                language = ReviewLanguage.FR,
                severityThreshold = Severity.MAJOR,
                maxComments = 4,
                focus = setOf(Category.SECURITY, Category.BUG),
                commentOn = CommentOn.entries.last(),
                suggestions = false,
                instructions = "Prefer early returns.",
                maxChangedLines = 800,
                skipDrafts = false,
                skipBotAuthors = true,
                provider = ProviderPreference.GROQ,
            )

        store.save(7, SavedSettings(settings, updatedBy = "octocat", updatedAt = savedAt))

        store.saved(7) shouldBe SavedSettings(settings, "octocat", savedAt)
        store.settings(7) shouldBe settings
    }

    @Test
    fun `leaves unset what the admin did not set, and replaces the settings on each save`() {
        store.save(8, SavedSettings(SettingsOverrides(maxComments = 2, language = ReviewLanguage.EN), "hubot", savedAt))
        store.save(8, SavedSettings(SettingsOverrides(maxComments = 3)))

        store.saved(8) shouldBe SavedSettings(SettingsOverrides(maxComments = 3), updatedBy = null, updatedAt = null)
    }

    @Test
    fun `keeps the last copy of the file apart from the dashboard settings, with its problems`() {
        val file =
            FileSettingsSnapshot(
                ref = "main",
                readAt = savedAt,
                overrides = SettingsOverrides(language = ReviewLanguage.FR, exclude = listOf("docs/**")),
                issues =
                    listOf(
                        FileIssue(null, ConfigProblem.INVALID_FILE),
                        FileIssue("colour", ConfigProblem.UNKNOWN_SETTING),
                    ),
            )
        store.save(9, SavedSettings(SettingsOverrides(maxComments = 3), "octocat", savedAt))

        store.recordFile(9, file)

        store.fileSettings(9) shouldBe file
        store.settings(9) shouldBe SettingsOverrides(maxComments = 3)
    }

    @Test
    fun `tells a file with no setting from no file at all, and replaces the copy on each review`() {
        store.recordFile(9, FileSettingsSnapshot("main", savedAt, SettingsOverrides(maxComments = 1), emptyList()))
        store.recordFile(9, FileSettingsSnapshot("develop", savedAt, SettingsOverrides(), emptyList()))

        store.fileSettings(9) shouldBe FileSettingsSnapshot("develop", savedAt, SettingsOverrides(), emptyList())

        store.recordFile(9, FileSettingsSnapshot("main", savedAt, overrides = null, issues = emptyList()))

        store.fileSettings(9) shouldBe FileSettingsSnapshot("main", savedAt, overrides = null, issues = emptyList())
    }
}
