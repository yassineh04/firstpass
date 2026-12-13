package io.github.yassineh04.firstpass.api

import org.springframework.boot.context.properties.ConfigurationProperties
import java.net.URI

/**
 * The settings of the API under `firstpass.*`. application.properties fills them from the
 * environment variables of `.env.example`; the secrets are never printed. In Lambda, the sign-in
 * settings come from SSM Parameter Store instead (LambdaConfiguration).
 */
@ConfigurationProperties("firstpass")
class ApiProperties(
    /** Where the dashboard is served; the API sends the browser back to it after the sign-in. */
    val dashboardUrl: String,
    val github: GitHub,
    val session: SessionSettings,
    val dynamodb: DynamoDb,
) {
    /** The only origin allowed to call the API from a browser (design 9): the dashboard's scheme, host and port. */
    val dashboardOrigin: String
        get() = URI.create(dashboardUrl).let { "${it.scheme}://${it.rawAuthority}" }

    /** The OAuth client of the GitHub App, for the sign-in on this machine. */
    class GitHub(
        val clientId: String,
        val clientSecret: String,
        /** Registered as a callback URL of the app; GitHub compares it exactly. */
        val redirectUri: String,
    ) {
        override fun toString(): String = "GitHub(clientId=$clientId, clientSecret=****, redirectUri=$redirectUri)"
    }

    class SessionSettings(
        /** Base64 of at least 32 random bytes: the HS256 key of the session tokens. */
        val signingKey: String,
    ) {
        override fun toString(): String = "SessionSettings(signingKey=****)"
    }

    /** The table of FirstPass; on DynamoDB Local when [endpoint] is set. */
    class DynamoDb(
        val endpoint: String,
        val table: String,
    )
}
