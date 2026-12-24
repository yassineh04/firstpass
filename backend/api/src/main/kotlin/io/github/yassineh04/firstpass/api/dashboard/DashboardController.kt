package io.github.yassineh04.firstpass.api.dashboard

import io.github.yassineh04.firstpass.api.ApiProblem
import io.github.yassineh04.firstpass.api.ProblemCodes
import io.github.yassineh04.firstpass.core.auth.RepoPermission
import io.github.yassineh04.firstpass.core.auth.Session
import io.github.yassineh04.firstpass.core.dashboard.DashboardRepository
import io.github.yassineh04.firstpass.core.dashboard.DashboardService
import io.github.yassineh04.firstpass.core.dashboard.InstallationUsage
import io.github.yassineh04.firstpass.core.dashboard.RepositoryChange
import io.github.yassineh04.firstpass.core.store.InstallationRecord
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.time.Instant

/** An installation of the app the user can reach, as FirstPass recorded it. */
data class InstallationView(
    val id: Long,
    val account: String,
    val accountType: String,
    val suspended: Boolean,
) {
    companion object {
        fun of(record: InstallationRecord) =
            InstallationView(record.installationId, record.accountLogin, record.accountType, record.suspended)
    }
}

/** Who allowed the reviews of a private repository, and when. */
data class ConsentView(
    val by: String,
    val at: Instant,
)

/**
 * A repository as the signed-in user sees it, with their permission on it. [installationId] names the
 * installation it came through, whose daily quota its reviews use.
 */
data class RepositoryView(
    val id: Long,
    val installationId: Long,
    val fullName: String,
    val private: Boolean,
    val enabled: Boolean,
    val consent: ConsentView?,
    val permission: RepoPermission,
) {
    companion object {
        fun of(seen: DashboardRepository): RepositoryView {
            val record = seen.record
            val consent = record.consentAt?.let { ConsentView(record.consentBy.orEmpty(), it) }
            return RepositoryView(
                id = record.repository.id,
                installationId = record.installationId,
                fullName = record.repository.fullName,
                private = record.repository.private,
                enabled = record.enabled,
                consent = consent,
                permission = seen.permission,
            )
        }
    }
}

/** The change an admin asks for. Enabling a private repository needs [consent] set to true. */
data class RepositoryUpdate(
    val enabled: Boolean,
    val consent: Boolean = false,
)

/** Today's reviews of one installation against its daily limit, reset at [resetsAt] (midnight UTC). */
data class UsageView(
    val installationId: Long,
    val account: String,
    val reviews: Int,
    val limit: Int,
    val resetsAt: Instant,
) {
    companion object {
        fun of(usage: InstallationUsage) =
            UsageView(usage.installationId, usage.accountLogin, usage.reviews, usage.limit, usage.resetsAt)
    }
}

/**
 * The installations and repositories of the signed-in user; only an admin changes a repository.
 * Every check uses the permissions stored in the session at sign-in, never a value sent by the
 * client.
 */
@RestController
@RequestMapping("/api/v1")
class DashboardController(
    private val dashboard: DashboardService,
) {
    @GetMapping("/installations")
    fun installations(
        @AuthenticationPrincipal session: Session,
    ): List<InstallationView> = dashboard.installations(session).map(InstallationView::of)

    /** The repositories of one of the user's installations; 404 for any other installation. */
    @GetMapping("/installations/{installationId}/repos")
    fun repositories(
        @AuthenticationPrincipal session: Session,
        @PathVariable installationId: Long,
    ): List<RepositoryView> =
        dashboard.repositories(session, installationId)?.map(RepositoryView::of) ?: throw notFound("installations")

    /** Enables or disables a repository: admins only, with consent for a private repository. */
    @PatchMapping("/repos/{repoId}")
    fun update(
        @AuthenticationPrincipal session: Session,
        @PathVariable repoId: Long,
        @RequestBody update: RepositoryUpdate,
    ): RepositoryView =
        when (val change = dashboard.change(session, repoId, update.enabled, update.consent)) {
            is RepositoryChange.Changed -> RepositoryView.of(change.repository)
            RepositoryChange.NotFound -> throw notFound("repositories")
            RepositoryChange.Forbidden -> throw notAdmin()
            RepositoryChange.ConsentRequired -> throw consentRequired()
        }

    @GetMapping("/usage")
    fun usage(
        @AuthenticationPrincipal session: Session,
    ): List<UsageView> = dashboard.usage(session).map(UsageView::of)

    private companion object {
        fun notFound(what: String) =
            ApiProblem(HttpStatus.NOT_FOUND, ProblemCodes.NOT_FOUND, "None of your $what has this id.")

        fun notAdmin() =
            ApiProblem(
                HttpStatus.FORBIDDEN,
                ProblemCodes.FORBIDDEN,
                "Only an admin of the repository can change its status.",
            )

        fun consentRequired() =
            ApiProblem(
                HttpStatus.BAD_REQUEST,
                ProblemCodes.CONSENT_REQUIRED,
                "Enabling a private repository needs \"consent\": true.",
            )
    }
}
