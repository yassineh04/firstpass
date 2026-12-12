package io.github.yassineh04.firstpass.core.dashboard

import io.github.yassineh04.firstpass.core.auth.RepoPermission
import io.github.yassineh04.firstpass.core.auth.Session
import io.github.yassineh04.firstpass.core.settings.ConfigIssue
import io.github.yassineh04.firstpass.core.settings.DashboardSettingsInput
import io.github.yassineh04.firstpass.core.settings.EffectiveSetting
import io.github.yassineh04.firstpass.core.settings.EffectiveSettings
import io.github.yassineh04.firstpass.core.settings.SettingsInput
import io.github.yassineh04.firstpass.core.store.FileSettingsSnapshot
import io.github.yassineh04.firstpass.core.store.SavedSettings
import java.time.Clock
import java.time.temporal.ChronoUnit

/** What the dashboard reads and saves about the settings of a repository (design 8, access pattern 3). */
interface SettingsEditorStore {
    /** The settings an admin saved in the dashboard; null when there are none. */
    fun saved(repoId: Long): SavedSettings?

    /** Replaces the dashboard settings of [repoId]. */
    fun save(
        repoId: Long,
        settings: SavedSettings,
    )

    /** What the review worker last read of `.firstpass.yml`; null before the first review. */
    fun fileSettings(repoId: Long): FileSettingsSnapshot?
}

/** The settings of one repository as the dashboard shows them. */
data class RepositorySettings(
    val repository: DashboardRepository,
    /** Every setting, its value and where it comes from. */
    val effective: List<EffectiveSetting>,
    val dashboard: SavedSettings?,
    val file: FileSettingsSnapshot?,
)

/** The outcome of a save of settings asked from the dashboard. */
sealed interface SettingsChange {
    data class Changed(
        val settings: RepositorySettings,
    ) : SettingsChange

    /** The user cannot see the repository, or FirstPass does not know it: the answer hides which. */
    data object NotFound : SettingsChange

    /** The user sees the repository but is not its admin (FR-22). */
    data object Forbidden : SettingsChange

    /** At least one setting is wrong: nothing is saved. */
    data class Invalid(
        val issues: List<ConfigIssue>,
    ) : SettingsChange
}

/**
 * The settings page of the dashboard (design 9, FR-22): anyone who sees a repository sees its
 * settings; only its admin changes them. The file of the repository still wins over what the
 * dashboard saves, and the page says so setting by setting.
 */
class SettingsService(
    store: DashboardStore,
    private val settings: SettingsEditorStore,
    private val clock: Clock,
) {
    private val access = RepositoryAccess(store)

    /** Null when the user cannot see the repository, or FirstPass does not know it. */
    fun view(
        session: Session,
        repoId: Long,
    ): RepositorySettings? = access.find(session, repoId)?.let { describe(it, settings.saved(repoId)) }

    /**
     * Replaces the dashboard settings with [input], read by the rules of `.firstpass.yml`
     * ([DashboardSettingsInput]), and records the admin's login and the time.
     */
    fun update(
        session: Session,
        repoId: Long,
        input: Map<String, Any?>,
    ): SettingsChange {
        val repository = access.find(session, repoId)
        return when {
            repository == null -> SettingsChange.NotFound
            !repository.permission.allows(RepoPermission.ADMIN) -> SettingsChange.Forbidden
            else -> save(repository, DashboardSettingsInput.read(input), session.user.login)
        }
    }

    private fun save(
        repository: DashboardRepository,
        input: SettingsInput,
        login: String,
    ): SettingsChange =
        when (input) {
            is SettingsInput.Invalid -> SettingsChange.Invalid(input.issues)
            is SettingsInput.Valid -> SettingsChange.Changed(describe(repository, saved(repository, input, login)))
        }

    private fun saved(
        repository: DashboardRepository,
        input: SettingsInput.Valid,
        login: String,
    ): SavedSettings {
        val saved = SavedSettings(input.overrides, login, clock.instant().truncatedTo(ChronoUnit.MILLIS))
        settings.save(repository.record.repository.id, saved)
        return saved
    }

    private fun describe(
        repository: DashboardRepository,
        saved: SavedSettings?,
    ): RepositorySettings {
        val file = settings.fileSettings(repository.record.repository.id)
        return RepositorySettings(repository, EffectiveSettings.explain(saved?.overrides, file?.overrides), saved, file)
    }
}

/** Which repository of the table the session may see, the same way for every page of the dashboard. */
internal class RepositoryAccess(
    private val store: DashboardStore,
) {
    /**
     * The repository of [repoId] with the user's permission, when they can see it on GitHub and it
     * is recorded in one of their installations; null otherwise, whichever the reason.
     */
    fun find(
        session: Session,
        repoId: Long,
    ): DashboardRepository? {
        val permission = session.repoPermissions[repoId] ?: return null
        val record = store.repository(repoId)?.takeIf { it.installationId in session.installationIds }
        return record?.let { DashboardRepository(it, permission) }
    }
}
