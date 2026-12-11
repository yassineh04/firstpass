package io.github.yassineh04.firstpass.core.auth

import io.github.yassineh04.firstpass.core.webhook.RepositoryRef
import java.time.Instant

/** What a signed-in user may do on a repository, from the strongest to the weakest (design 9). */
enum class RepoPermission {
    ADMIN,
    WRITE,
    READ,
    ;

    /** True when this permission is at least [needed]: an admin may also write and read. */
    fun allows(needed: RepoPermission): Boolean = ordinal <= needed.ordinal

    companion object {
        /**
         * The permission from GitHub's flags for one repository; null when the user may not even
         * read it. Maintain counts as write: only admins change what FirstPass does on a repository.
         */
        fun of(
            admin: Boolean,
            maintain: Boolean,
            push: Boolean,
            triage: Boolean,
            pull: Boolean,
        ): RepoPermission? =
            when {
                admin -> ADMIN
                maintain || push -> WRITE
                triage || pull -> READ
                else -> null
            }
    }
}

/** The GitHub account of a signed-in user. */
data class GitHubUser(
    val id: Long,
    val login: String,
    val avatarUrl: String?,
)

/** A repository the user can reach through the app, with the user's permission on it. */
data class AccessibleRepository(
    val repository: RepositoryRef,
    val permission: RepoPermission,
)

/** An installation of the app the user can reach, with its repositories. */
data class AccessibleInstallation(
    val installationId: Long,
    val accountLogin: String,
    val repositories: List<AccessibleRepository>,
)

/** A user access token of GitHub: used during the sign-in only, never stored and never printed. */
class UserToken(
    val value: String,
) {
    override fun toString(): String = "UserToken(****)"
}

/**
 * A signed-in user (design 8, entity Session): who they are, the installations they can reach and
 * their permission on each repository, computed at sign-in. Its [id] is the `jti` of the session JWT.
 */
data class Session(
    val id: String,
    val user: GitHubUser,
    val installationIds: Set<Long>,
    val repoPermissions: Map<Long, RepoPermission>,
    val expiresAt: Instant,
)

/** A sign-in started on GitHub and not finished yet (design 8, entity OAuth state). */
data class PendingSignIn(
    val state: String,
    /** The PKCE secret, kept on the server; only its SHA-256 hash goes to GitHub. */
    val codeVerifier: String,
    val returnTo: String,
    val expiresAt: Instant,
)

/** The one-time code the dashboard trades for its session JWT (design 8, entity Exchange code). */
data class ExchangeCode(
    val code: String,
    val sessionId: String,
    val expiresAt: Instant,
)
