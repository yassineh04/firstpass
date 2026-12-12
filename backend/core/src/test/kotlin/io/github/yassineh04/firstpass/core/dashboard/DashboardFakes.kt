package io.github.yassineh04.firstpass.core.dashboard

import io.github.yassineh04.firstpass.core.store.FileSettingsSnapshot
import io.github.yassineh04.firstpass.core.store.InstallationRecord
import io.github.yassineh04.firstpass.core.store.RepositoryRecord
import io.github.yassineh04.firstpass.core.store.SavedSettings

/** The dashboard's view of the table, in memory; [gone] repositories vanish just before a save. */
internal class MemoryDashboardStore : DashboardStore {
    val installations = mutableMapOf<Long, InstallationRecord>()
    private val repositories = mutableMapOf<Long, RepositoryRecord>()
    val gone = mutableSetOf<Long>()
    val saved = mutableListOf<RepositoryRecord>()

    fun add(record: RepositoryRecord) {
        repositories[record.repository.id] = record
    }

    override fun installations(installationIds: Collection<Long>) = installationIds.mapNotNull(installations::get)

    override fun repositories(installationId: Long) =
        repositories.values.filter { it.installationId == installationId }.sortedBy { it.repository.id }

    override fun repository(repoId: Long) = repositories[repoId]

    override fun saveStatus(repository: RepositoryRecord): Boolean {
        val id = repository.repository.id
        if (id in gone || id !in repositories) return false
        val known = repositories.getValue(id)
        repositories[id] =
            known.copy(
                enabled = repository.enabled,
                consentBy = repository.consentBy ?: known.consentBy,
                consentAt = repository.consentAt ?: known.consentAt,
            )
        saved += repository
        return true
    }
}

/** The settings the dashboard saves and the copies of the file the worker records, in memory. */
internal class MemorySettingsEditorStore : SettingsEditorStore {
    val saved = mutableMapOf<Long, SavedSettings>()
    val files = mutableMapOf<Long, FileSettingsSnapshot>()

    override fun saved(repoId: Long) = saved[repoId]

    override fun save(
        repoId: Long,
        settings: SavedSettings,
    ) {
        saved[repoId] = settings
    }

    override fun fileSettings(repoId: Long) = files[repoId]
}
