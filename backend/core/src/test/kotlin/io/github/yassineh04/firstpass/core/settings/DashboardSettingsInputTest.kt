package io.github.yassineh04.firstpass.core.settings

import io.github.yassineh04.firstpass.core.finding.Category
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import org.junit.jupiter.api.Test

class DashboardSettingsInputTest {
    @Test
    fun `accepts the keys and values of the file, and leaves out the settings set to null`() {
        val input =
            mapOf(
                "language" to "FR",
                "max_comments" to 4,
                "focus" to listOf("bugs", "security"),
                "exclude" to "docs/**",
                "instructions" to null,
            )

        DashboardSettingsInput.read(input) shouldBe
            SettingsInput.Valid(
                SettingsOverrides(
                    language = ReviewLanguage.FR,
                    maxComments = 4,
                    focus = setOf(Category.BUG, Category.SECURITY),
                    exclude = listOf("docs/**"),
                ),
            )
        DashboardSettingsInput.read(emptyMap()) shouldBe SettingsInput.Valid(SettingsOverrides())
    }

    @Test
    fun `refuses every wrong setting at once, with what it accepts, including those the dashboard does not edit`() {
        val input =
            mapOf(
                "max_comments" to 51,
                "include" to listOf("src/{oops"),
                "colour" to "blue",
                "version" to 1,
                "enabled" to false,
                "language" to "en",
            )

        val issues = DashboardSettingsInput.read(input).shouldBeInstanceOf<SettingsInput.Invalid>().issues

        issues shouldContainExactlyInAnyOrder
            listOf(
                ConfigIssue("max_comments", ConfigProblem.INVALID_VALUE, Expectation.WholeNumber(0..50)),
                ConfigIssue("include", ConfigProblem.INVALID_VALUE, Expectation.Patterns),
                ConfigIssue("colour", ConfigProblem.UNKNOWN_SETTING),
                ConfigIssue("version", ConfigProblem.UNKNOWN_SETTING),
                ConfigIssue("enabled", ConfigProblem.UNKNOWN_SETTING),
            )
    }

    @Test
    fun `refuses instructions longer than the model reads, which the file only warns about`() {
        DashboardSettingsInput.read(mapOf("instructions" to "x".repeat(1001))) shouldBe
            SettingsInput.Invalid(listOf(ConfigIssue("instructions", ConfigProblem.TOO_LONG)))
        DashboardSettingsInput.read(mapOf("instructions" to "x".repeat(1000))) shouldBe
            SettingsInput.Valid(SettingsOverrides(instructions = "x".repeat(1000)))
    }

    @Test
    fun `refuses more patterns, or longer ones, than the dashboard keeps`() {
        val many = (1..51).map { "src/module$it/**" }
        val long = "src/" + "a".repeat(197)

        DashboardSettingsInput.read(mapOf("include" to many, "exclude" to listOf(long))) shouldBe
            SettingsInput.Invalid(
                listOf(
                    ConfigIssue("include", ConfigProblem.TOO_LONG),
                    ConfigIssue("exclude", ConfigProblem.TOO_LONG),
                ),
            )
        DashboardSettingsInput.read(mapOf("include" to many.take(50), "exclude" to listOf(long.dropLast(1)))) shouldBe
            SettingsInput.Valid(SettingsOverrides(include = many.take(50), exclude = listOf(long.dropLast(1))))
    }

    @Test
    fun `answers at most 50 problems, with the names of the settings cut to 100 characters`() {
        val input = (1..60).associate { "unknown$it" + "k".repeat(200) to true }

        val issues = DashboardSettingsInput.read(input).shouldBeInstanceOf<SettingsInput.Invalid>().issues

        issues.size shouldBe 50
        issues.first() shouldBe ConfigIssue("unknown1" + "k".repeat(92), ConfigProblem.UNKNOWN_SETTING)
    }

    @Test
    fun `tells the form what each setting accepts, with the bounds of the dashboard`() {
        DashboardSettingsInput.rule("language") shouldBe DashboardRule(Expectation.OneOf(listOf("en", "fr")))
        DashboardSettingsInput.rule("max_comments") shouldBe DashboardRule(Expectation.WholeNumber(0..50))
        DashboardSettingsInput.rule("suggestions") shouldBe DashboardRule(Expectation.TrueOrFalse)
        DashboardSettingsInput.rule("focus") shouldBe
            DashboardRule(Expectation.ListOf(Category.entries.map { it.wireName }))
        DashboardSettingsInput.rule("instructions") shouldBe DashboardRule(Expectation.Text, maxLength = 1000)
        DashboardSettingsInput.rule("exclude") shouldBe
            DashboardRule(Expectation.Patterns, maxLength = 200, maxItems = 50)
        DashboardSettingsInput.rule("include") shouldBe
            DashboardRule(Expectation.Patterns, maxLength = 200, maxItems = 50)
    }

    @Test
    fun `has no rule for what the dashboard does not set`() {
        DashboardSettingsInput.rule("enabled") shouldBe null
        DashboardSettingsInput.rule("version") shouldBe null
        DashboardSettingsInput.rule("colour") shouldBe null
    }

    @Test
    fun `has a rule for every other setting of the file`() {
        val keys = EffectiveSettings.explain(dashboard = null, file = null).map { it.key }

        keys.filter { DashboardSettingsInput.rule(it) == null } shouldBe listOf("enabled")
    }
}
