package io.github.yassineh04.firstpass.api

import io.github.yassineh04.firstpass.api.auth.AuthConfiguration
import io.github.yassineh04.firstpass.api.auth.SignInSettings
import io.github.yassineh04.firstpass.core.auth.GitHubUser
import io.github.yassineh04.firstpass.core.auth.Session
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import javax.crypto.spec.SecretKeySpec

class AuthConfigurationTest {
    private val clock = Clock.systemUTC()
    private var reads = 0
    private val configuration =
        AuthConfiguration {
            reads++
            SignInSettings(
                "Iv1.client",
                "client-secret-value",
                "https://api.example/api/v1/auth/callback",
                SecretKeySpec(ByteArray(32) { it.toByte() }, "HmacSHA256"),
            )
        }

    @Test
    fun `builds the sign-in without reading its settings, then reads them once, when a request needs them`() {
        val github = configuration.gitHubUsers()
        val signIn = configuration.signInService(github, MemorySignInStore(), clock)
        val decoder = configuration.jwtDecoder()
        val tokens = configuration.sessionTokens(clock)
        reads shouldBe 0

        signIn.start("/repos") shouldContain "client_id=Iv1.client"
        val session =
            Session("session-1", GitHubUser(5, "octocat", null), emptySet(), emptyMap(), Instant.now().plusSeconds(600))
        decoder.decode(tokens.issue(session)).id shouldBe "session-1"

        reads shouldBe 1
    }
}
