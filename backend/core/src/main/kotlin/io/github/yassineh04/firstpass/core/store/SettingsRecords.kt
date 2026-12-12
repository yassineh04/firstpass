package io.github.yassineh04.firstpass.core.store

import io.github.yassineh04.firstpass.core.prompt.PromptBuilder
import io.github.yassineh04.firstpass.core.redaction.SecretRedactor
import io.github.yassineh04.firstpass.core.settings.ConfigIssues
import io.github.yassineh04.firstpass.core.settings.ConfigProblem
import io.github.yassineh04.firstpass.core.settings.ParsedConfig
import io.github.yassineh04.firstpass.core.settings.SettingsOverrides
import java.time.Instant
import java.time.temporal.ChronoUnit

/** The settings an admin saved in the dashboard, with who saved them and when (unknown for older ones). */
data class SavedSettings(
    val overrides: SettingsOverrides,
    val updatedBy: String? = null,
    val updatedAt: Instant? = null,
)

/** One problem of `.firstpass.yml`, as the dashboard shows it: neither the value nor the parser's message. */
data class FileIssue(
    val setting: String?,
    val problem: ConfigProblem,
)

/**
 * What the review worker last read of `.firstpass.yml` on [ref], at [readAt]: the dashboard shows
 * it, so that the API never needs the private key of the app (ADR 0017). [overrides] is null when
 * the branch has no file.
 */
data class FileSettingsSnapshot(
    val ref: String,
    val readAt: Instant,
    val overrides: SettingsOverrides?,
    val issues: List<FileIssue>,
) {
    val found: Boolean get() = overrides != null

    companion object {
        /**
         * The copy of [config] the dashboard may keep: instructions as the model receives them,
         * without secrets and cut to its limit; a bounded list of problems; the time to the millisecond.
         */
        fun of(
            ref: String,
            readAt: Instant,
            config: ParsedConfig?,
        ): FileSettingsSnapshot =
            FileSettingsSnapshot(
                ref = ref,
                readAt = readAt.truncatedTo(ChronoUnit.MILLIS),
                overrides =
                    config?.overrides?.let { overrides ->
                        overrides.copy(
                            instructions =
                                overrides.instructions
                                    ?.let(SecretRedactor::redactText)
                                    ?.take(PromptBuilder.MAX_INSTRUCTIONS),
                        )
                    },
                issues = ConfigIssues.bounded(config?.issues.orEmpty()).map { FileIssue(it.setting, it.problem) },
            )
    }
}

/** The settings of a repository as the review worker uses them: the dashboard's, and a copy of the file it reads. */
interface RepositorySettingsStore {
    /** The settings an admin saved in the dashboard; null when there are none. */
    fun settings(repoId: Long): SettingsOverrides?

    /** Replaces the copy of `.firstpass.yml` the dashboard shows. */
    fun recordFile(
        repoId: Long,
        snapshot: FileSettingsSnapshot,
    )
}
