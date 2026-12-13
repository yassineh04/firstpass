package io.github.yassineh04.firstpass.api.auth

import io.github.yassineh04.firstpass.api.ApiProperties
import io.github.yassineh04.firstpass.api.LAMBDA_PROFILE
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Profile
import javax.crypto.SecretKey

/** What the sign-in and the session tokens need. The secrets stay in memory and are never printed. */
class SignInSettings(
    val clientId: String,
    val clientSecret: String,
    /** Registered as a callback URL of the GitHub App; GitHub compares it exactly. */
    val redirectUri: String,
    /** The HS256 key of the session tokens. */
    val signingKey: SecretKey,
) {
    override fun toString(): String =
        "SignInSettings(clientId=$clientId, clientSecret=****, redirectUri=$redirectUri, signingKey=****)"
}

/**
 * Where the sign-in settings come from (ADR 0020): `.env` on this machine, SSM Parameter Store in
 * Lambda. AuthConfiguration loads them once, when a request first needs them.
 */
fun interface SignInSettingsSource {
    fun load(): SignInSettings
}

/**
 * On this machine (ADR 0016): the values of `.env`, checked at startup, so that a missing one
 * stops bootRun at once with the name of the variable to add.
 */
@Configuration
@Profile("!$LAMBDA_PROFILE")
class LocalSignInConfiguration(
    private val properties: ApiProperties,
) {
    @Bean
    fun signInSettingsSource(): SignInSettingsSource {
        val github = properties.github
        val settings =
            SignInSettings(
                required(github.clientId, "GITHUB_CLIENT_ID"),
                required(github.clientSecret, "GITHUB_CLIENT_SECRET"),
                github.redirectUri,
                SessionKey.decode(properties.session.signingKey),
            )
        return SignInSettingsSource { settings }
    }

    private fun required(
        value: String,
        name: String,
    ): String {
        require(value.isNotBlank()) { "$name is missing: add it to .env (docs/github-app-setup.md)." }
        return value
    }
}
