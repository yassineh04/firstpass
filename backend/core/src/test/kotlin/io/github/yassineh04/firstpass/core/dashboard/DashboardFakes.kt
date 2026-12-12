package io.github.yassineh04.firstpass.core.dashboard

import io.github.yassineh04.firstpass.core.store.FileSettingsSnapshot
import io.github.yassineh04.firstpass.core.store.FindingRecord
import io.github.yassineh04.firstpass.core.store.InstallationRecord
import io.github.yassineh04.firstpass.core.store.RepositoryRecord
import io.github.yassineh04.firstpass.core.store.ReviewRunRecord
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

/** Review runs and findings in memory, paged like a DynamoDB query: a full page always has a next cursor. */
internal class MemoryReviewHistoryStore : ReviewHistoryStore {
    val runs = mutableListOf<ReviewRunRecord>()
    val findings = mutableMapOf<String, List<FindingRecord>>()

    /** The page sizes asked for, the runs looked up by id, and the runs whose findings were read. */
    val limits = mutableListOf<Int>()
    val lookups = mutableListOf<String>()
    val findingReads = mutableListOf<String>()

    override fun runs(
        repoId: Long,
        after: RunCursor?,
        limit: Int,
    ): RunPage {
        limits += limit
        val newestFirst =
            runs
                .filter { it.repoId == repoId }
                .sortedWith(compareByDescending<ReviewRunRecord> { it.receivedAt }.thenByDescending { it.runId })
        val start = if (after == null) 0 else newestFirst.indexOfFirst { RunCursor.of(it) == after } + 1
        val page = newestFirst.drop(start).take(limit)
        return RunPage(page, page.lastOrNull()?.takeIf { page.size == limit }?.let(RunCursor::of))
    }

    override fun run(runId: String): ReviewRunRecord? {
        lookups += runId
        return runs.find { it.runId == runId }
    }

    override fun findings(runId: String): List<FindingRecord> {
        findingReads += runId
        return findings[runId].orEmpty()
    }
}
