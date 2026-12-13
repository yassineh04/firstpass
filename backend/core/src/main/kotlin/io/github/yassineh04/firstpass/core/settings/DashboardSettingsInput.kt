package io.github.yassineh04.firstpass.core.settings

import io.github.yassineh04.firstpass.core.prompt.PromptBuilder

/** The settings sent from the dashboard, once read. */
sealed interface SettingsInput {
    data class Valid(
        val overrides: SettingsOverrides,
    ) : SettingsInput

    /** Every wrong setting at once, so that the form can show them all; nothing is saved. */
    data class Invalid(
        val issues: List<ConfigIssue>,
    ) : SettingsInput
}

/** What the dashboard accepts under one key: the rule of `.firstpass.yml`, and its own bounds. */
data class DashboardRule(
    val expected: Expectation,
    /** The longest text, or the longest pattern. */
    val maxLength: Int? = null,
    /** The most patterns. */
    val maxItems: Int? = null,
)

/**
 * Reads the settings an admin saves in the dashboard (ADR 0017). They use the keys and values of
 * `.firstpass.yml` and its rules, with three differences: a wrong setting refuses the whole save
 * instead of being ignored, `version` and `enabled` are not settings of the dashboard (its switch
 * enables a repository), and what the dashboard keeps is bounded, since it is stored for every
 * review: instructions the model would not read, or more and longer patterns, are refused.
 */
object DashboardSettingsInput {
    const val MAX_PATTERNS = 50
    const val MAX_PATTERN_LENGTH = 200
    private val NOT_SETTINGS = setOf("version", "enabled")
    private const val INSTRUCTIONS = "instructions"
    private val PATTERN_SETTINGS = setOf("include", "exclude")

    fun read(tree: Map<String, Any?>): SettingsInput {
        val refused = tree.keys.filter { it in NOT_SETTINGS }.map { ConfigIssue(it, ConfigProblem.UNKNOWN_SETTING) }
        val parsed = RepositoryConfig.parse(tree - NOT_SETTINGS)
        val issues = refused + parsed.issues + tooManyPatterns(parsed.overrides)
        return if (issues.isEmpty()) {
            SettingsInput.Valid(parsed.overrides)
        } else {
            SettingsInput.Invalid(ConfigIssues.bounded(issues))
        }
    }

    /**
     * What the form of the dashboard accepts under [key]; null for what the dashboard does not set
     * (`version`, `enabled`) and for unknown keys. The bounds are those [read] checks.
     */
    fun rule(key: String): DashboardRule? {
        val setting = ConfigSettings.ALL[key]?.takeIf { key !in NOT_SETTINGS } ?: return null
        return when (key) {
            INSTRUCTIONS -> DashboardRule(setting.expected, maxLength = PromptBuilder.MAX_INSTRUCTIONS)
            in PATTERN_SETTINGS -> DashboardRule(setting.expected, MAX_PATTERN_LENGTH, MAX_PATTERNS)
            else -> DashboardRule(setting.expected)
        }
    }

    private fun tooManyPatterns(overrides: SettingsOverrides): List<ConfigIssue> =
        listOf("include" to overrides.include, "exclude" to overrides.exclude)
            .filter { (_, patterns) ->
                patterns != null &&
                    (patterns.size > MAX_PATTERNS || patterns.any { it.length > MAX_PATTERN_LENGTH })
            }.map { (key, _) -> ConfigIssue(key, ConfigProblem.TOO_LONG) }
}

/** What FirstPass keeps or answers about wrong settings, which may come from anyone: a bounded list. */
internal object ConfigIssues {
    const val MAX_ISSUES = 50
    const val MAX_SETTING_LENGTH = 100

    fun bounded(issues: List<ConfigIssue>): List<ConfigIssue> =
        issues.take(MAX_ISSUES).map { it.copy(setting = it.setting?.take(MAX_SETTING_LENGTH)) }
}
