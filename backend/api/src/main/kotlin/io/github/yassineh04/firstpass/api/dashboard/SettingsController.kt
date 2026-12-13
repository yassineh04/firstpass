package io.github.yassineh04.firstpass.api.dashboard

import io.github.yassineh04.firstpass.api.ApiProblem
import io.github.yassineh04.firstpass.api.ProblemCodes
import io.github.yassineh04.firstpass.core.auth.Session
import io.github.yassineh04.firstpass.core.dashboard.RepositorySettings
import io.github.yassineh04.firstpass.core.dashboard.SettingsChange
import io.github.yassineh04.firstpass.core.dashboard.SettingsService
import io.github.yassineh04.firstpass.core.settings.ConfigIssue
import io.github.yassineh04.firstpass.core.settings.ConfigProblem
import io.github.yassineh04.firstpass.core.settings.DashboardRule
import io.github.yassineh04.firstpass.core.settings.DashboardSettingsInput
import io.github.yassineh04.firstpass.core.settings.EffectiveSetting
import io.github.yassineh04.firstpass.core.settings.EffectiveSettings
import io.github.yassineh04.firstpass.core.settings.Expectation
import io.github.yassineh04.firstpass.core.settings.SettingSource
import io.github.yassineh04.firstpass.core.settings.SettingsOverrides
import io.github.yassineh04.firstpass.core.store.FileSettingsSnapshot
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.time.Instant

/**
 * One setting under its key in `.firstpass.yml`, its value as the file writes it, where it comes
 * from, and what the dashboard accepts for it: null when the dashboard does not set it (`enabled`,
 * which the switch of the repository sets).
 */
data class SettingView(
    val key: String,
    val value: Any,
    val source: SettingSource,
    val expected: ExpectedView?,
) {
    companion object {
        fun of(setting: EffectiveSetting) =
            SettingView(
                setting.key,
                setting.value,
                setting.source,
                DashboardSettingsInput.rule(setting.key)?.let(ExpectedView::of),
            )
    }
}

/** One problem of the file: the setting, when there is one, and what is wrong; never the value. */
data class FileIssueView(
    val setting: String?,
    val problem: ConfigProblem,
)

/** What the review worker last read of `.firstpass.yml` on [ref], at [readAt]. */
data class FileSettingsView(
    val ref: String,
    val readAt: Instant,
    val found: Boolean,
    val settings: Map<String, Any>,
    val issues: List<FileIssueView>,
) {
    companion object {
        fun of(file: FileSettingsSnapshot) =
            FileSettingsView(
                ref = file.ref,
                readAt = file.readAt,
                found = file.found,
                settings = written(file.overrides),
                issues = file.issues.map { FileIssueView(it.setting, it.problem) },
            )
    }
}

/**
 * The settings page of a repository: every setting with its source, what the dashboard saved
 * (by the keys of the file), who saved it and when, and the copy of the file of the last review.
 */
data class RepositorySettingsView(
    val repository: RepositoryView,
    val settings: List<SettingView>,
    val dashboard: Map<String, Any>,
    val updatedBy: String?,
    val updatedAt: Instant?,
    val file: FileSettingsView?,
) {
    companion object {
        fun of(settings: RepositorySettings) =
            RepositorySettingsView(
                repository = RepositoryView.of(settings.repository),
                settings = settings.effective.map(SettingView::of),
                dashboard = written(settings.dashboard?.overrides),
                updatedBy = settings.dashboard?.updatedBy,
                updatedAt = settings.dashboard?.updatedAt,
                file = settings.file?.let(FileSettingsView::of),
            )
    }
}

/** What one source sets, by the keys and values of `.firstpass.yml`; nothing when there is no source. */
private fun written(overrides: SettingsOverrides?): Map<String, Any> =
    overrides?.let(EffectiveSettings::written).orEmpty()

/**
 * What a setting accepts: [kind], with its [values] or its [min] and [max] when it has some, and the
 * bounds of the dashboard: [maxLength] for a text or each pattern, [maxItems] for the patterns.
 */
data class ExpectedView(
    val kind: String,
    val values: List<String>? = null,
    val min: Int? = null,
    val max: Int? = null,
    val maxLength: Int? = null,
    val maxItems: Int? = null,
) {
    companion object {
        fun of(rule: DashboardRule): ExpectedView =
            of(rule.expected).copy(maxLength = rule.maxLength, maxItems = rule.maxItems)

        fun of(expected: Expectation): ExpectedView =
            when (expected) {
                is Expectation.OneOf -> ExpectedView("one_of", values = expected.values)
                is Expectation.ListOf -> ExpectedView("list_of", values = expected.values)
                is Expectation.WholeNumber -> between(expected.range)
                Expectation.TrueOrFalse -> ExpectedView("true_or_false")
                Expectation.Text -> ExpectedView("text")
                Expectation.Patterns -> ExpectedView("patterns")
            }

        private fun between(range: IntRange) = ExpectedView("whole_number", min = range.first, max = range.last)
    }
}

/** One wrong setting of a save, in the `errors` member of the `invalid_settings` problem. */
data class SettingErrorView(
    val setting: String?,
    val problem: ConfigProblem,
    val expected: ExpectedView?,
)

/**
 * The settings of a repository (design 9, FR-22, ADR 0017): anyone who sees the repository reads
 * them, only its admin replaces them. A save uses the keys and values of `.firstpass.yml`.
 */
@RestController
@RequestMapping("/api/v1/repos/{repoId}/settings")
class SettingsController(
    private val settings: SettingsService,
) {
    @GetMapping
    fun view(
        @AuthenticationPrincipal session: Session,
        @PathVariable repoId: Long,
    ): RepositorySettingsView = settings.view(session, repoId)?.let(RepositorySettingsView::of) ?: throw notFound()

    /**
     * Replaces the dashboard settings with the JSON object sent, such as `{"language": "fr"}`; a
     * setting left out comes from the file or the default again. Admins only.
     */
    @PutMapping
    fun update(
        @AuthenticationPrincipal session: Session,
        @PathVariable repoId: Long,
        @RequestBody input: Map<String, Any?>,
    ): RepositorySettingsView =
        when (val change = settings.update(session, repoId, input)) {
            is SettingsChange.Changed -> RepositorySettingsView.of(change.settings)
            SettingsChange.NotFound -> throw notFound()
            SettingsChange.Forbidden -> throw notAdmin()
            is SettingsChange.Invalid -> throw invalid(change.issues)
        }

    private companion object {
        fun notFound() =
            ApiProblem(HttpStatus.NOT_FOUND, ProblemCodes.NOT_FOUND, "None of your repositories has this id.")

        fun notAdmin() =
            ApiProblem(
                HttpStatus.FORBIDDEN,
                ProblemCodes.FORBIDDEN,
                "Only an admin of the repository can change its settings.",
            )

        fun invalid(issues: List<ConfigIssue>) =
            ApiProblem(
                HttpStatus.BAD_REQUEST,
                ProblemCodes.INVALID_SETTINGS,
                "Some settings are not valid; nothing was saved.",
                mapOf("errors" to issues.map(::errorOf)),
            )

        fun errorOf(issue: ConfigIssue) =
            SettingErrorView(issue.setting, issue.problem, issue.expected?.let(ExpectedView::of))
    }
}
