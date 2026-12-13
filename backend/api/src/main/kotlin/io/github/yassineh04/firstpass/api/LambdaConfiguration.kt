package io.github.yassineh04.firstpass.api

import io.github.yassineh04.firstpass.api.auth.SessionKey
import io.github.yassineh04.firstpass.api.auth.SignInSettings
import io.github.yassineh04.firstpass.api.auth.SignInSettingsSource
import io.github.yassineh04.firstpass.aws.SsmSettings
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Profile

/** Reads parameters from SSM Parameter Store: each parameter name maps to the setting it provides. */
fun interface ParameterStore {
    fun load(parameters: Map<String, String>): Map<String, String>
}

/**
 * In Lambda (ADR 0020): the sign-in settings come from SSM Parameter Store under `SSM_PREFIX`
 * (default `/firstpass`), the region and credentials from the function. AuthConfiguration loads
 * them on first use, never during SnapStart's initialization.
 */
@Configuration
@Profile(LAMBDA_PROFILE)
class LambdaConfiguration {
    /** The SSM client is built on the first read only. */
    @Bean
    fun parameterStore(): ParameterStore = ParameterStore { parameters -> SsmSettings.create().load(parameters) }

    @Bean
    fun signInSettingsSource(
        parameters: ParameterStore,
        @Value("\${SSM_PREFIX:/firstpass}") prefix: String,
    ): SignInSettingsSource = SsmSignInSettings(parameters, prefix)
}

/**
 * The sign-in settings from four SSM parameters, read in one call (ADR 0020): the OAuth
 * client of the GitHub App, the signing key of the session tokens, and the URL of the API, from
 * which the callback URL follows. The URL is only known once the function exists, so it is a
 * parameter rather than a variable of the function.
 */
class SsmSignInSettings(
    private val parameters: ParameterStore,
    private val prefix: String,
) : SignInSettingsSource {
    override fun load(): SignInSettings {
        val values =
            parameters.load(
                mapOf(
                    "$prefix/github/client-id" to CLIENT_ID,
                    "$prefix/github/client-secret" to CLIENT_SECRET,
                    "$prefix/auth/jwt-signing-key" to SIGNING_KEY,
                    "$prefix/api/url" to API_URL,
                ),
            )
        return SignInSettings(
            clientId = values.getValue(CLIENT_ID),
            clientSecret = values.getValue(CLIENT_SECRET),
            redirectUri = callback(values.getValue(API_URL)),
            signingKey = SessionKey.decode(values.getValue(SIGNING_KEY), "$prefix/auth/jwt-signing-key"),
        )
    }

    private fun callback(apiUrl: String): String {
        val url = apiUrl.trim().trimEnd('/')
        require(url.startsWith("https://")) { "$prefix/api/url must be the https URL of the function." }
        return "$url$CALLBACK_PATH"
    }

    private companion object {
        const val CLIENT_ID = "clientId"
        const val CLIENT_SECRET = "clientSecret"
        const val SIGNING_KEY = "signingKey"
        const val API_URL = "apiUrl"
        const val CALLBACK_PATH = "/api/v1/auth/callback"
    }
}
