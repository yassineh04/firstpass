package io.github.yassineh04.firstpass.api

import io.github.yassineh04.firstpass.core.auth.GitHubUser
import io.github.yassineh04.firstpass.core.auth.RepoPermission
import io.github.yassineh04.firstpass.core.auth.Session
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.maps.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import org.junit.jupiter.api.Test
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.security.oauth2.jose.jws.MacAlgorithm
import org.springframework.security.oauth2.jwt.JwsHeader
import org.springframework.security.oauth2.jwt.JwtClaimsSet
import org.springframework.security.oauth2.jwt.JwtEncoderParameters
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import java.security.SecureRandom
import java.time.Instant
import java.util.Base64
import javax.crypto.spec.SecretKeySpec

class SignInRoutesTest : ApiTest() {
    @Test
    fun `sends the browser to GitHub and keeps only a dashboard route to come back to`() {
        val state = startSignIn(returnTo = "https://evil.example/repos")

        store.pending.getValue(state).returnTo shouldBe "/repos"
    }

    @Test
    fun `signs the user in and sends the browser to the dashboard with a one-time code`() {
        val state = startSignIn(returnTo = "/repos/7")
        val before = store.sessions.keys.toSet()

        val redirect = callback("code" to "github-code", "state" to state)

        redirect.keys shouldBe setOf("code", "returnTo")
        redirect.getValue("returnTo") shouldBe "/repos/7"
        val session = store.sessions.values.single { it.id !in before }
        session.user shouldBe GitHubUser(5, "octocat", "https://avatars.test/5")
        session.installationIds shouldContainExactly setOf(42L)
        session.repoPermissions shouldContainExactly mapOf(7L to RepoPermission.ADMIN)
        store.pending.keys.contains(state) shouldBe false
    }

    @Test
    fun `sends the browser back with an error when the state is forged or the user declined`() {
        callback("code" to "github-code", "state" to "forged") shouldContainExactly mapOf("error" to "invalid_state")
        callback("code" to "github-code") shouldContainExactly mapOf("error" to "invalid_state")

        val state = startSignIn()
        callback("error" to "access_denied", "state" to state) shouldContainExactly mapOf("error" to "denied")
    }

    @Test
    fun `sends the browser back with an error when GitHub fails during the sign-in`() {
        val state = startSignIn()
        github.failing = true

        callback("code" to "github-code", "state" to state) shouldContainExactly mapOf("error" to "github_unavailable")
    }

    @Test
    fun `trades the code once for a session token that opens the profile`() {
        val code = callback("code" to "github-code", "state" to startSignIn()).getValue("code")

        val first = exchange(code)
        first.status shouldBe 200
        val signedIn = body(first.contentAsString)
        signedIn.path("tokenType").asString() shouldBe "Bearer"
        signedIn.path("user").path("login").asString() shouldBe "octocat"
        Instant.parse(signedIn.path("expiresAt").asString()).isAfter(Instant.now()) shouldBe true

        val (header, claims) =
            signedIn
                .path("token")
                .asString()
                .split('.')
                .take(2)
                .map { body(String(Base64.getUrlDecoder().decode(it))) }
        header.path("alg").asString() shouldBe "HS256"
        claims.path("sub").asString() shouldBe "5"
        claims.path("login").asString() shouldBe "octocat"
        store.sessions.containsKey(claims.path("jti").asString()) shouldBe true
        (claims.path("exp").asLong() - claims.path("iat").asLong()) shouldBe 3600

        val profile = me(signedIn.path("token").asString())
        profile.status shouldBe 200
        body(profile.contentAsString).let {
            it.path("id").asLong() shouldBe 5
            it.path("login").asString() shouldBe "octocat"
            it.path("avatarUrl").asString() shouldBe "https://avatars.test/5"
        }

        problem(exchange(code), 400, "invalid_exchange_code")
    }

    @Test
    fun `refuses a request without a token or with a forged one`() {
        val missing = mvc.perform(get("/api/v1/me")).andReturn().response
        problem(missing, 401, "unauthenticated")
        missing.getHeader(HttpHeaders.WWW_AUTHENTICATE)!! shouldStartWith "Bearer"

        val session = newSession()
        val otherKey = ByteArray(32).also(SecureRandom()::nextBytes)
        problem(me(sign(otherKey, claims(session.id, "5"))), 401, "unauthenticated")
        problem(me("not-a-token"), 401, "unauthenticated")
    }

    @Test
    fun `refuses an expired token, and a token whose session belongs to someone else`() {
        val session = newSession()
        val now = Instant.now()

        val expired = claims(session.id, "5", issuedAt = now.minusSeconds(600), expiresAt = now.minusSeconds(300))

        problem(me(sign(signingKey, expired)), 401, "unauthenticated")
        problem(me(sign(signingKey, claims(session.id, "6"))), 401, "unauthenticated")
        me(sign(signingKey, claims(session.id, "5"))).status shouldBe 200
    }

    @Test
    fun `revokes the token when the user signs out`() {
        val token = signIn()

        val logout =
            mvc
                .perform(
                    post("/api/v1/auth/logout").header(HttpHeaders.AUTHORIZATION, "Bearer $token"),
                ).andReturn()
                .response

        logout.status shouldBe 204
        problem(me(token), 401, "unauthenticated")
    }

    @Test
    fun `answers malformed requests with Problem Details and a stable code`() {
        val unreadable =
            mvc
                .perform(post("/api/v1/auth/exchange").contentType(MediaType.APPLICATION_JSON).content("{"))
                .andReturn()
                .response
        problem(unreadable, 400, "bad_request")
        problem(mvc.perform(get("/api/v1/auth/exchange")).andReturn().response, 405, "method_not_allowed")
    }

    private fun claims(
        sessionId: String,
        subject: String,
        issuedAt: Instant = Instant.now(),
        expiresAt: Instant = issuedAt.plusSeconds(600),
    ): JwtClaimsSet =
        JwtClaimsSet
            .builder()
            .subject(subject)
            .id(sessionId)
            .issuedAt(issuedAt)
            .expiresAt(expiresAt)
            .build()

    private fun sign(
        key: ByteArray,
        claims: JwtClaimsSet,
    ): String {
        val encoder =
            NimbusJwtEncoder
                .withSecretKey(
                    SecretKeySpec(key, "HmacSHA256"),
                ).algorithm(MacAlgorithm.HS256)
                .build()
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).tokenValue
    }

    /** Signs in and returns the session it opened. */
    private fun newSession(): Session {
        val before = store.sessions.keys.toSet()
        signIn()
        return store.sessions.values.single { it.id !in before }
    }

    private fun me(token: String) =
        mvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer $token")).andReturn().response

    private fun problem(
        response: MockHttpServletResponse,
        status: Int,
        code: String,
    ) {
        response.status shouldBe status
        response.contentType shouldBe MediaType.APPLICATION_PROBLEM_JSON_VALUE
        body(response.contentAsString).let {
            it.path("status").asInt() shouldBe status
            it.path("code").asString() shouldBe code
        }
    }
}
