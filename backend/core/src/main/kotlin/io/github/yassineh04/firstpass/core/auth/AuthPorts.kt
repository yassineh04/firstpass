package io.github.yassineh04.firstpass.core.auth

import java.security.SecureRandom
import java.util.Base64

/** The GitHub calls of the sign-in, made with the user's own token (design 9, ADR 0005). */
interface GitHubUserPort {
    /** The GitHub page where the user authorizes the app, with the state and the PKCE challenge. */
    fun authorizeUrl(
        state: String,
        codeChallenge: String,
        redirectUri: String,
    ): String

    /** Trades the code GitHub returned for a user access token; the client secret stays in the adapter. */
    fun exchangeCode(
        code: String,
        codeVerifier: String,
        redirectUri: String,
    ): UserToken

    fun user(token: UserToken): GitHubUser

    /** The installations of the app the user can reach, with each repository and the user's permission. */
    fun accessibleInstallations(token: UserToken): List<AccessibleInstallation>
}

/** Where the pending sign-ins, the exchange codes and the sessions are kept. */
interface SignInStore {
    fun savePendingSignIn(pending: PendingSignIn)

    /** Removes and returns the pending sign-in of [state] in one step, so that a state is used once. */
    fun takePendingSignIn(state: String): PendingSignIn?

    fun saveExchangeCode(exchange: ExchangeCode)

    /** Removes and returns the exchange code in one step, so that a code is used once. */
    fun takeExchangeCode(code: String): ExchangeCode?

    fun saveSession(session: Session)

    fun session(id: String): Session?

    fun deleteSession(id: String)
}

/** Draws the unguessable values of the sign-in: states, PKCE secrets, session ids and exchange codes. */
fun interface SecretSource {
    fun next(): String

    companion object {
        private const val BYTES = 32
        private val random = SecureRandom()
        private val encoder = Base64.getUrlEncoder().withoutPadding()

        /** 32 random bytes in URL-safe Base64: 43 characters, also a valid PKCE code verifier. */
        val SECURE: SecretSource = SecretSource { encoder.encodeToString(ByteArray(BYTES).also(random::nextBytes)) }
    }
}
