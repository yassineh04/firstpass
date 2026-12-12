package io.github.yassineh04.firstpass.core.settings

/** Where the value of a setting comes from, in the order of [SettingsResolver]. */
enum class SettingSource {
    DEFAULT,
    DASHBOARD,
    FILE,
}

/** One setting under its key in `.firstpass.yml`, with its value as the file writes it. */
data class EffectiveSetting(
    val key: String,
    val value: Any,
    val source: SettingSource,
)

/**
 * The settings of a repository as the dashboard explains them: each key of `.firstpass.yml`, its
 * value and where it comes from. The file wins over the dashboard, which wins over the default,
 * exactly as [SettingsResolver] merges them for the review.
 */
object EffectiveSettings {
    private val DEFAULTS: Map<String, Any> = written(ReviewSettings().asOverrides())

    fun explain(
        dashboard: SettingsOverrides?,
        file: SettingsOverrides?,
    ): List<EffectiveSetting> {
        val fromFile = file?.let(::written).orEmpty()
        val fromDashboard = dashboard?.let(::written).orEmpty()
        return DEFAULTS.map { (key, default) ->
            fromFile[key]?.let { EffectiveSetting(key, it, SettingSource.FILE) }
                ?: fromDashboard[key]?.let { EffectiveSetting(key, it, SettingSource.DASHBOARD) }
                ?: EffectiveSetting(key, default, SettingSource.DEFAULT)
        }
    }

    /**
     * The settings [overrides] sets, by the keys and values of `.firstpass.yml`, in the order of
     * the file's keys; [RepositoryConfig] reads them back the same. Categories keep their order.
     */
    fun written(overrides: SettingsOverrides): Map<String, Any> =
        with(overrides) {
            listOf(
                "enabled" to enabled,
                "language" to language?.name?.lowercase(),
                "severity_threshold" to severityThreshold?.wireName,
                "max_comments" to maxComments,
                "comment_on" to commentOn?.name?.lowercase(),
                "focus" to focus?.sorted()?.map { it.wireName },
                "include" to include,
                "exclude" to exclude,
                "max_changed_lines" to maxChangedLines,
                "suggestions" to suggestions,
                "skip_drafts" to skipDrafts,
                "skip_bot_authors" to skipBotAuthors,
                "provider" to provider?.name?.lowercase(),
                "instructions" to instructions,
            ).mapNotNull { (key, value) -> value?.let { key to it } }.toMap()
        }

    private fun ReviewSettings.asOverrides() =
        SettingsOverrides(
            enabled = enabled,
            include = include,
            exclude = exclude,
            language = language,
            severityThreshold = severityThreshold,
            maxComments = maxComments,
            focus = focus,
            commentOn = commentOn,
            suggestions = suggestions,
            instructions = instructions,
            maxChangedLines = maxChangedLines,
            skipDrafts = skipDrafts,
            skipBotAuthors = skipBotAuthors,
            provider = provider,
        )
}
