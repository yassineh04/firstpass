package io.github.yassineh04.firstpass.core.dashboard

import io.github.yassineh04.firstpass.core.auth.RepoPermission
import io.github.yassineh04.firstpass.core.auth.Session
import io.github.yassineh04.firstpass.core.quota.QuotaLimits
import io.github.yassineh04.firstpass.core.quota.QuotaPolicy
import io.github.yassineh04.firstpass.core.store.InstallationRecord
import io.github.yassineh04.firstpass.core.store.RepositoryRecord
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

/** What the dashboard reads and changes about installations and repositories (design 8 and 9). */
interface DashboardStore {
    /** The recorded installations among [installationIds]; the unknown ones are left out. */
    fun installations(installationIds: Collection<Long>): List<InstallationRecord>

    /** Every repository recorded for [installationId] (design 8, access pattern 1). */
    fun repositories(installationId: Long): List<RepositoryRecord>

    /** The repository of [repoId], whatever its installation (design 8, access pattern 2). */
    fun repository(repoId: Long): RepositoryRecord?

    /**
     * Saves whether [repository] is enabled and, when it has one, its consent; a recorded consent is
     * never removed. False when the repository is no longer recorded: it is never created again here.
     */
    fun saveStatus(repository: RepositoryRecord): Boolean
}

/** The daily review counters of the quotas (design 7.9), as the dashboard reads them. */
fun interface ReviewCounts {
    /** The reviews counted on [day] (`yyyy-MM-dd`, UTC) for each of [installationIds] that has any. */
    fun reviews(
        installationIds: Collection<Long>,
        day: String,
    ): Map<Long, Int>
}

/** A repository as the signed-in user sees it: its record and their permission on it. */
data class DashboardRepository(
    val record: RepositoryRecord,
    val permission: RepoPermission,
)

/** Today's reviews of one installation against its daily limit, reset at [resetsAt]. */
data class InstallationUsage(
    val installationId: Long,
    val accountLogin: String,
    val reviews: Int,
    val limit: Int,
    val resetsAt: Instant,
)

/** The outcome of a change of status asked from the dashboard. */
sealed interface RepositoryChange {
    data class Changed(
        val repository: DashboardRepository,
    ) : RepositoryChange

    /** The user cannot see the repository, or FirstPass does not know it: the answer hides which. */
    data object NotFound : RepositoryChange

    /** The user sees the repository but is not its admin (FR-22). */
    data object Forbidden : RepositoryChange

    /** Enabling a private repository needs the admin's explicit consent (FR-03). */
    data object ConsentRequired : RepositoryChange
}

/**
 * The installations and repositories of the dashboard (design 9, FR-03 and FR-22). Every decision
 * uses the session, computed from GitHub at sign-in, never a value sent by the client.
 */
class DashboardService(
    private val store: DashboardStore,
    private val counts: ReviewCounts,
    limits: QuotaLimits,
    private val clock: Clock,
) {
    private val quota = QuotaPolicy(limits, clock)

    /** The user's installations that FirstPass has recorded, by account name. */
    fun installations(session: Session): List<InstallationRecord> =
        store.installations(session.installationIds).sortedBy { it.accountLogin.lowercase() }

    /**
     * The repositories of [installationId] the user can see, by name, with their permission; null
     * when the installation is not one of theirs.
     */
    fun repositories(
        session: Session,
        installationId: Long,
    ): List<DashboardRepository>? {
        if (installationId !in session.installationIds) return null
        return store
            .repositories(installationId)
            .sortedBy { it.repository.fullName.lowercase() }
            .mapNotNull { record ->
                session.repoPermissions[record.repository.id]?.let { DashboardRepository(record, it) }
            }
    }

    /**
     * Enables or disables a repository (FR-22). Enabling a private one needs [consent], recorded
     * with the user's login and the time (FR-03); disabling keeps the last consent, and enabling
     * again asks for a new one.
     */
    fun change(
        session: Session,
        repoId: Long,
        enabled: Boolean,
        consent: Boolean,
    ): RepositoryChange {
        val permission = session.repoPermissions[repoId]
        val admin = permission?.allows(RepoPermission.ADMIN) == true
        val record =
            if (admin) store.repository(repoId)?.takeIf { it.installationId in session.installationIds } else null
        return when {
            permission == null -> RepositoryChange.NotFound
            !admin -> RepositoryChange.Forbidden
            record == null -> RepositoryChange.NotFound
            enabled && record.repository.private && !consent -> RepositoryChange.ConsentRequired
            else -> save(withStatus(record, enabled, session.user.login), permission)
        }
    }

    /** A private repository enabled carries the consent of [login], now; any other change keeps the last one. */
    private fun withStatus(
        record: RepositoryRecord,
        enabled: Boolean,
        login: String,
    ): RepositoryRecord =
        if (enabled && record.repository.private) {
            record.copy(enabled = true, consentBy = login, consentAt = clock.instant().truncatedTo(ChronoUnit.MILLIS))
        } else {
            record.copy(enabled = enabled)
        }

    private fun save(
        changed: RepositoryRecord,
        permission: RepoPermission,
    ): RepositoryChange =
        if (store.saveStatus(changed)) {
            RepositoryChange.Changed(DashboardRepository(changed, permission))
        } else {
            RepositoryChange.NotFound
        }

    /** Today's reviews of each of the user's installations, against the daily limit (design 7.9). */
    fun usage(session: Session): List<InstallationUsage> {
        val installations = installations(session)
        val reviews = counts.reviews(installations.map { it.installationId }, quota.dayKey())
        val resetsAt =
            quota
                .today()
                .plusDays(1)
                .atStartOfDay(ZoneOffset.UTC)
                .toInstant()
        return installations.map {
            InstallationUsage(
                installationId = it.installationId,
                accountLogin = it.accountLogin,
                reviews = reviews[it.installationId] ?: 0,
                limit = quota.limits.reviewsPerInstallationPerDay,
                resetsAt = resetsAt,
            )
        }
    }
}
