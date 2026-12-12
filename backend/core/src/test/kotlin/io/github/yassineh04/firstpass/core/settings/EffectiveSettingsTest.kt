package io.github.yassineh04.firstpass.core.settings

import io.github.yassineh04.firstpass.core.diff.CommentOn
import io.github.yassineh04.firstpass.core.finding.Category
import io.github.yassineh04.firstpass.core.finding.Severity
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class EffectiveSettingsTest {
    @Test
    fun `lists every setting of the file with its default when no source sets it`() {
        val effective = EffectiveSettings.explain(dashboard = null, file = null)

        effective.map { it.key } shouldContainExactly
            listOf(
                "enabled",
                "language",
                "severity_threshold",
                "max_comments",
                "comment_on",
                "focus",
                "include",
                "exclude",
                "max_changed_lines",
                "suggestions",
                "skip_drafts",
                "skip_bot_authors",
                "provider",
                "instructions",
            )
        effective.map { it.source }.toSet() shouldBe setOf(SettingSource.DEFAULT)
        effective.associate { it.key to it.value } shouldBe
            mapOf(
                "enabled" to true,
                "language" to "en",
                "severity_threshold" to "minor",
                "max_comments" to 10,
                "comment_on" to "added_lines",
                "focus" to listOf("bug", "security", "performance", "reliability", "tests"),
                "include" to emptyList<String>(),
                "exclude" to emptyList<String>(),
                "max_changed_lines" to 1500,
                "suggestions" to true,
                "skip_drafts" to true,
                "skip_bot_authors" to true,
                "provider" to "auto",
                "instructions" to "",
            )
    }

    @Test
    fun `takes each value from the file first, then from the dashboard, as the review worker does`() {
        val dashboard =
            SettingsOverrides(language = ReviewLanguage.FR, maxComments = 4, exclude = listOf("docs/**"))
        val file = SettingsOverrides(language = ReviewLanguage.EN, focus = setOf(Category.SECURITY))

        val effective = EffectiveSettings.explain(dashboard, file).associateBy { it.key }

        effective.getValue("language") shouldBe EffectiveSetting("language", "en", SettingSource.FILE)
        effective.getValue("focus") shouldBe EffectiveSetting("focus", listOf("security"), SettingSource.FILE)
        effective.getValue("max_comments") shouldBe EffectiveSetting("max_comments", 4, SettingSource.DASHBOARD)
        effective.getValue("exclude") shouldBe EffectiveSetting("exclude", listOf("docs/**"), SettingSource.DASHBOARD)
        effective.getValue("provider") shouldBe EffectiveSetting("provider", "auto", SettingSource.DEFAULT)
        val resolved = SettingsResolver.resolve(dashboard, file)
        resolved.language shouldBe ReviewLanguage.EN
        resolved.maxComments shouldBe 4
    }

    @Test
    fun `writes only what one source sets, by the keys and values of the file`() {
        val overrides =
            SettingsOverrides(
                focus = setOf(Category.SECURITY, Category.BUG),
                severityThreshold = Severity.MAJOR,
                commentOn = CommentOn.DIFF_CONTEXT,
                provider = ProviderPreference.GROQ,
                skipDrafts = false,
                maxChangedLines = 800,
            )

        EffectiveSettings.written(overrides) shouldBe
            mapOf(
                "severity_threshold" to "major",
                "comment_on" to "diff_context",
                "focus" to listOf("bug", "security"),
                "max_changed_lines" to 800,
                "skip_drafts" to false,
                "provider" to "groq",
            )
        EffectiveSettings.written(SettingsOverrides()) shouldBe emptyMap()
    }

    @Test
    fun `writes what the rules of the file read back the same`() {
        val overrides =
            SettingsOverrides(
                enabled = false,
                include = listOf("src/**"),
                exclude = listOf("docs/**", "*.md"),
                language = ReviewLanguage.FR,
                severityThreshold = Severity.NIT,
                maxComments = 0,
                focus = Category.entries.toSet(),
                commentOn = CommentOn.ADDED_LINES,
                suggestions = false,
                instructions = "Prefer early returns.",
                maxChangedLines = 20_000,
                skipDrafts = true,
                skipBotAuthors = false,
                provider = ProviderPreference.GEMINI,
            )

        EffectiveSettings.written(overrides).keys shouldBe ConfigSettings.ALL.keys
        RepositoryConfig.parse(EffectiveSettings.written(overrides)) shouldBe ParsedConfig(overrides, emptyList())
    }
}
