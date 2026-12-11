package io.github.yassineh04.firstpass.api.auth

import io.github.yassineh04.firstpass.api.ApiProperties
import io.github.yassineh04.firstpass.core.auth.GitHubUserPort
import io.github.yassineh04.firstpass.core.auth.SignInService
import io.github.yassineh04.firstpass.core.auth.SignInStore
import io.github.yassineh04.firstpass.github.GitHubHttp
import io.github.yassineh04.firstpass.github.GitHubUserClient
import io.github.yassineh04.firstpass.github.UserAuthCredentials
import io.github.yassineh04.firstpass.persistence.DynamoSignInStore
import io.github.yassineh04.firstpass.persistence.FirstPassTable
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.security.oauth2.jose.jws.MacAlgorithm
import org.springframework.security.oauth2.jwt.JwtDecoder
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder
import java.time.Clock
import java.util.Base64
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

/** The sign-in of design 9: core's SignInService with its adapters, and the session tokens. */
@Configuration
class AuthConfiguration(
    private val properties: ApiProperties,
) {
    private val key: SecretKey by lazy { SessionKey.decode(properties.session.signingKey) }

    @Bean
    fun clock(): Clock = Clock.systemUTC()

    @Bean
    fun signInStore(): SignInStore {
        val dynamo = properties.dynamodb
        val table =
            FirstPassTable.fromSettings(
                mapOf(
                    "DYNAMODB_ENDPOINT" to dynamo.endpoint,
                    "DYNAMODB_TABLE" to dynamo.table,
                ),
            )
        // Local only: on AWS, Terraform creates the table.
        if (dynamo.endpoint.isNotBlank()) table.createIfMissing()
        return DynamoSignInStore(table)
    }

    @Bean
    fun gitHubUsers(): GitHubUserPort {
        val github = properties.github
        val credentials =
            UserAuthCredentials(
                required(github.clientId, "GITHUB_CLIENT_ID"),
                required(github.clientSecret, "GITHUB_CLIENT_SECRET"),
            )
        return GitHubUserClient(GitHubHttp(), credentials)
    }

    @Bean
    fun signInService(
        github: GitHubUserPort,
        store: SignInStore,
        clock: Clock,
    ) = SignInService(github, store, clock, properties.github.redirectUri)

    /** Checks the signature, the algorithm and the expiry of each session token. */
    @Bean
    fun jwtDecoder(): JwtDecoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build()

    @Bean
    fun sessionTokens(clock: Clock) =
        SessionTokens(NimbusJwtEncoder.withSecretKey(key).algorithm(MacAlgorithm.HS256).build(), clock)

    private fun required(
        value: String,
        name: String,
    ): String {
        require(value.isNotBlank()) { "$name is missing: add it to .env (docs/github-app-setup.md)." }
        return value
    }
}

/** The HS256 key of the session tokens, from FIRSTPASS_JWT_SIGNING_KEY; its value is never printed. */
internal object SessionKey {
    /** HS256 needs a key of 256 bits at least. */
    private const val MIN_BYTES = 32
    private const val NAME = "FIRSTPASS_JWT_SIGNING_KEY"

    fun decode(encoded: String): SecretKey {
        require(encoded.isNotBlank()) { "$NAME is missing: add it to .env (docs/github-app-setup.md)." }
        val bytes = runCatching { Base64.getDecoder().decode(encoded.trim()) }.getOrNull()
        requireNotNull(bytes) { "$NAME must be written in Base64." }
        require(bytes.size >= MIN_BYTES) { "$NAME must hold at least $MIN_BYTES random bytes." }
        return SecretKeySpec(bytes, "HmacSHA256")
    }
}
