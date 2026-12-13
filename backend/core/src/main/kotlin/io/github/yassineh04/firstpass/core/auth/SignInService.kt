package io.github.yassineh04.firstpass.core.auth

import java.security.MessageDigest
import java.time.Clock
import java.time.Duration
import java.util.Base64

/** Why a sign-in did not finish. */
enum class SignInFailure {
    /** The state is unknown, already used or expired: the request cannot be trusted. */
    INVALID_STATE,

    /** The user declined on GitHub, or GitHub reported an error. */
    DENIED,

    /** GitHub returned without a code. */
    MISSING_CODE,
}

sealed interface SignInResult {
    data class SignedIn(
        val exchangeCode: String,
        val returnTo: String,
    ) : SignInResult

    data class Failed(
        val reason: SignInFailure,
    ) : SignInResult
}

/** The SHA-256 challenge of a PKCE code verifier (RFC 7636, method S256). */
object Pkce {
    private val encoder = Base64.getUrlEncoder().withoutPadding()

    fun challenge(verifier: String): String =
        encoder.encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))
}

/** The dashboard route to open after the sign-in: a relative path of the dashboard, never another site. */
object ReturnPath {
    const val DEFAULT = "/repos"
    private const val MAX_LENGTH = 100

    /** A slash, then letters, digits, slashes, hyphens and underscores only: no host, scheme or query. */
    private val ROUTE = Regex("/[A-Za-z0-9/_-]*")

    fun sanitize(path: String?): String =
        path?.takeIf { it.length <= MAX_LENGTH && ROUTE.matches(it) && !it.startsWith("//") } ?: DEFAULT
}

/**
 * The sign-in with GitHub (design 9, ADR 0005 and 0006): a state and a PKCE secret per attempt,
 * the user's token used once to read who they are and what they can reach, then thrown away; a
 * session of 1 hour; a one-time exchange code of 60 seconds for the dashboard.
 *
 * [redirectUri] is read each time a sign-in needs it, not when the service is built: in Lambda,
 * it comes from SSM Parameter Store on first use, after SnapStart's initialization.
 */
class SignInService(
    private val github: GitHubUserPort,
    private val store: SignInStore,
    private val clock: Clock,
    private val redirectUri: () -> String,
    private val secrets: SecretSource = SecretSource.SECURE,
) {
    /** Returns the GitHub page to send the browser to. */
    fun start(returnTo: String?): String {
        val pending =
            PendingSignIn(
                secrets.next(),
                secrets.next(),
                ReturnPath.sanitize(returnTo),
                clock.instant().plus(STATE_LIFETIME),
            )
        store.savePendingSignIn(pending)
        return github.authorizeUrl(pending.state, Pkce.challenge(pending.codeVerifier), redirectUri())
    }

    /**
     * Finishes the sign-in when GitHub sends the browser back with [code] and [state], or [error].
     * The state is checked, and used up, before anything else: without it, nothing is trusted.
     */
    fun complete(
        code: String?,
        state: String?,
        error: String?,
    ): SignInResult {
        val pending = state?.let(store::takePendingSignIn)?.takeIf { it.expiresAt.isAfter(clock.instant()) }
        return when {
            pending == null -> SignInResult.Failed(SignInFailure.INVALID_STATE)
            error != null -> SignInResult.Failed(SignInFailure.DENIED)
            code.isNullOrBlank() -> SignInResult.Failed(SignInFailure.MISSING_CODE)
            else -> SignInResult.SignedIn(openSession(code, pending.codeVerifier), pending.returnTo)
        }
    }

    /** The session of a one-time exchange code, once; null when the code is unknown, used or expired. */
    fun exchange(code: String): Session? =
        store
            .takeExchangeCode(code)
            ?.takeIf { it.expiresAt.isAfter(clock.instant()) }
            ?.let { session(it.sessionId) }

    /** The session of [id], or null when it is unknown, signed out or expired. */
    fun session(id: String): Session? = store.session(id)?.takeIf { it.expiresAt.isAfter(clock.instant()) }

    fun signOut(id: String) = store.deleteSession(id)

    /** Reads the user and what they can reach with their token, which is then dropped; returns the exchange code. */
    private fun openSession(
        code: String,
        codeVerifier: String,
    ): String {
        val token = github.exchangeCode(code, codeVerifier, redirectUri())
        val installations = github.accessibleInstallations(token)
        val permissions = installations.flatMap { it.repositories }.associate { it.repository.id to it.permission }
        val now = clock.instant()
        val session =
            Session(
                id = secrets.next(),
                user = github.user(token),
                installationIds = installations.map { it.installationId }.toSet(),
                repoPermissions = permissions,
                expiresAt = now.plus(SESSION_LIFETIME),
            )
        store.saveSession(session)
        val exchange = ExchangeCode(secrets.next(), session.id, now.plus(EXCHANGE_LIFETIME))
        store.saveExchangeCode(exchange)
        return exchange.code
    }

    private companion object {
        val STATE_LIFETIME: Duration = Duration.ofMinutes(10)
        val SESSION_LIFETIME: Duration = Duration.ofHours(1)
        val EXCHANGE_LIFETIME: Duration = Duration.ofSeconds(60)
    }
}
