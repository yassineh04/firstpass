package io.github.yassineh04.firstpass.api.auth

import io.github.yassineh04.firstpass.core.auth.GitHubUserPort
import io.github.yassineh04.firstpass.core.auth.SignInService
import io.github.yassineh04.firstpass.core.auth.SignInStore
import io.github.yassineh04.firstpass.github.GitHubHttp
import io.github.yassineh04.firstpass.github.GitHubUserClient
import io.github.yassineh04.firstpass.github.UserAuthCredentials
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.security.oauth2.jose.jws.MacAlgorithm
import org.springframework.security.oauth2.jwt.JwtDecoder
import org.springframework.security.oauth2.jwt.JwtEncoder
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder
import java.time.Clock
import java.util.Base64
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

/**
 * The sign-in with GitHub (ADR 0005 and 0006): core's SignInService with its adapters, and the
 * session tokens. The settings are loaded once, when a request first needs them: in Lambda, after
 * SnapStart's restore, so that no secret is kept in a snapshot (ADR 0020).
 */
@Configuration
class AuthConfiguration(
    source: SignInSettingsSource,
) {
    private val settings by lazy(source::load)
    private val decoder by lazy {
        NimbusJwtDecoder.withSecretKey(settings.signingKey).macAlgorithm(MacAlgorithm.HS256).build()
    }
    private val encoder by lazy {
        NimbusJwtEncoder.withSecretKey(settings.signingKey).algorithm(MacAlgorithm.HS256).build()
    }

    @Bean
    fun clock(): Clock = Clock.systemUTC()

    @Bean
    fun gitHubUsers(): GitHubUserPort =
        GitHubUserClient(GitHubHttp(), { UserAuthCredentials(settings.clientId, settings.clientSecret) })

    @Bean
    fun signInService(
        github: GitHubUserPort,
        store: SignInStore,
        clock: Clock,
    ) = SignInService(github, store, clock, { settings.redirectUri })

    /** Checks the signature, the algorithm and the expiry of each session token. */
    @Bean
    fun jwtDecoder(): JwtDecoder = JwtDecoder { token -> decoder.decode(token) }

    @Bean
    fun sessionTokens(clock: Clock) = SessionTokens(JwtEncoder { parameters -> encoder.encode(parameters) }, clock)
}

/**
 * The HS256 key of the session tokens: FIRSTPASS_JWT_SIGNING_KEY on this machine, an SSM parameter
 * in Lambda. Errors name the setting, never its value.
 */
internal object SessionKey {
    /** HS256 needs a key of 256 bits at least. */
    private const val MIN_BYTES = 32
    private const val NAME = "FIRSTPASS_JWT_SIGNING_KEY"

    fun decode(
        encoded: String,
        name: String = NAME,
    ): SecretKey {
        require(encoded.isNotBlank()) { "$name is missing: add it to .env (docs/github-app-setup.md)." }
        val bytes = runCatching { Base64.getDecoder().decode(encoded.trim()) }.getOrNull()
        requireNotNull(bytes) { "$name must be written in Base64." }
        require(bytes.size >= MIN_BYTES) { "$name must hold at least $MIN_BYTES random bytes." }
        return SecretKeySpec(bytes, "HmacSHA256")
    }
}
