package io.github.yassineh04.firstpass.api

import org.springframework.boot.context.properties.ConfigurationProperties

/**
 * The settings of the API under `firstpass.*`. application.properties fills them from the
 * environment variables of `.env.example`; the secrets are never printed.
 */
@ConfigurationProperties("firstpass")
class ApiProperties(
    /** The only origin allowed to call the API from a browser: the dashboard (design 9). */
    val dashboardOrigin: String,
    val github: GitHub,
    val session: SessionSettings,
    val dynamodb: DynamoDb,
) {
    /** The OAuth client of the GitHub App, for the sign-in. */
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
