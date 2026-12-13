package io.github.yassineh04.firstpass.core.auth

import io.github.yassineh04.firstpass.core.webhook.RepositoryRef
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

class SignInServiceTest {
    private val t0 = Instant.parse("2026-12-11T10:00:00Z")
    private val clock = MovableClock(t0)
    private val github = FakeGitHubUsers()
    private val store = MemorySignInStore()
    private val secrets =
        ArrayDeque(listOf("state-1", "verifier-1", "session-1", "exchange-1", "state-2", "verifier-2"))
    private val service = SignInService(github, store, clock, { REDIRECT }) { secrets.removeFirst() }

    @Test
    fun `starts on GitHub with a state and a PKCE challenge, and keeps the secret on the server for 10 minutes`() {
        val url = service.start("/repos/7")

        url shouldBe "github:authorize?state=state-1&challenge=${Pkce.challenge("verifier-1")}&redirect=$REDIRECT"
        store.pending.values.single() shouldBe
            PendingSignIn("state-1", "verifier-1", "/repos/7", t0.plus(Duration.ofMinutes(10)))
    }

    @Test
    fun `reads the redirect URI when a sign-in needs it, not when the service is built`() {
        var reads = 0
        val service =
            SignInService(github, store, clock, {
                reads++
                REDIRECT
            }) { secrets.removeFirst() }
        reads shouldBe 0

        service.start("/repos/7")
        service.complete(code = "github-code", state = "state-1", error = null)

        reads shouldBe 2
        github.exchanges shouldContainExactly listOf(Triple("github-code", "verifier-1", REDIRECT))
    }

    @Test
    fun `creates a one-hour session with the user's installations and permissions, and a 60-second exchange code`() {
        service.start("/repos/7")

        val result = service.complete(code = "github-code", state = "state-1", error = null)

        result shouldBe SignInResult.SignedIn(exchangeCode = "exchange-1", returnTo = "/repos/7")
        github.exchanges shouldContainExactly listOf(Triple("github-code", "verifier-1", REDIRECT))
        store.sessions.getValue("session-1") shouldBe
            Session(
                id = "session-1",
                user = GitHubUser(5, "octocat", "https://avatars.example/5"),
                installationIds = setOf(42, 43),
                repoPermissions =
                    mapOf(
                        7L to RepoPermission.ADMIN,
                        8L to RepoPermission.READ,
                        9L to RepoPermission.WRITE,
                    ),
                expiresAt = t0.plus(Duration.ofHours(1)),
            )
        store.codes.getValue("exchange-1") shouldBe ExchangeCode("exchange-1", "session-1", t0.plusSeconds(60))
    }

    @Test
    fun `refuses an unknown, missing, used or expired state without calling GitHub`() {
        service.start("/repos/7")

        service.complete("github-code", state = "forged", error = null) shouldBe
            SignInResult.Failed(SignInFailure.INVALID_STATE)
        service.complete("github-code", state = null, error = null) shouldBe
            SignInResult.Failed(SignInFailure.INVALID_STATE)
        service.complete("github-code", "state-1", null).shouldBeInstanceOf<SignInResult.SignedIn>()
        service.complete("github-code", "state-1", null) shouldBe SignInResult.Failed(SignInFailure.INVALID_STATE)

        service.start("/repos/7")
        clock.now = t0.plus(Duration.ofMinutes(10))
        service.complete("github-code", "state-2", null) shouldBe SignInResult.Failed(SignInFailure.INVALID_STATE)
        github.exchanges.size shouldBe 1
    }

    @Test
    fun `stops when the user declines on GitHub or GitHub sends no code, after checking the state`() {
        service.start(null)
        service.complete(code = null, state = "state-1", error = "access_denied") shouldBe
            SignInResult.Failed(SignInFailure.DENIED)

        service.start(null)
        val second = store.pending.keys.single()
        service.complete(code = " ", state = second, error = null) shouldBe
            SignInResult.Failed(SignInFailure.MISSING_CODE)

        service.complete(code = null, state = "forged", error = "access_denied") shouldBe
            SignInResult.Failed(SignInFailure.INVALID_STATE)
        github.exchanges.shouldBeEmpty()
        store.sessions.shouldBeEmpty()
    }

    @Test
    fun `trades an exchange code for its session once, and only within 60 seconds`() {
        service.start(null)
        service.complete("github-code", "state-1", null)

        service.exchange("exchange-1").shouldNotBeNull().id shouldBe "session-1"
        service.exchange("exchange-1").shouldBeNull()
        service.exchange("forged").shouldBeNull()

        store.saveExchangeCode(ExchangeCode("late", "session-1", t0.plusSeconds(60)))
        clock.now = t0.plusSeconds(60)
        service.exchange("late").shouldBeNull()
    }

    @Test
    fun `ends a session when it expires or the user signs out`() {
        service.start(null)
        service.complete("github-code", "state-1", null)

        service.session("session-1").shouldNotBeNull()
        clock.now = t0.plus(Duration.ofHours(1))
        service.session("session-1").shouldBeNull()

        clock.now = t0
        service.signOut("session-1")
        service.session("session-1").shouldBeNull()
    }

    /** A GitHub where user 5, octocat, reaches two installations, and that records the codes it trades. */
    private class FakeGitHubUsers : GitHubUserPort {
        val exchanges = mutableListOf<Triple<String, String, String>>()

        override fun authorizeUrl(
            state: String,
            codeChallenge: String,
            redirectUri: String,
        ) = "github:authorize?state=$state&challenge=$codeChallenge&redirect=$redirectUri"

        override fun exchangeCode(
            code: String,
            codeVerifier: String,
            redirectUri: String,
        ): UserToken {
            exchanges += Triple(code, codeVerifier, redirectUri)
            return UserToken("ghu_test")
        }

        override fun user(token: UserToken) = GitHubUser(5, "octocat", "https://avatars.example/5")

        override fun accessibleInstallations(token: UserToken) =
            listOf(
                AccessibleInstallation(
                    42,
                    "octo",
                    listOf(
                        AccessibleRepository(RepositoryRef(7, "octo/sandbox", false), RepoPermission.ADMIN),
                        AccessibleRepository(RepositoryRef(8, "octo/docs", false), RepoPermission.READ),
                    ),
                ),
                AccessibleInstallation(
                    43,
                    "octo-org",
                    listOf(AccessibleRepository(RepositoryRef(9, "octo-org/api", true), RepoPermission.WRITE)),
                ),
            )
    }

    private class MemorySignInStore : SignInStore {
        val pending = mutableMapOf<String, PendingSignIn>()
        val codes = mutableMapOf<String, ExchangeCode>()
        val sessions = mutableMapOf<String, Session>()

        override fun savePendingSignIn(pending: PendingSignIn) {
            this.pending[pending.state] = pending
        }

        override fun takePendingSignIn(state: String) = pending.remove(state)

        override fun saveExchangeCode(exchange: ExchangeCode) {
            codes[exchange.code] = exchange
        }

        override fun takeExchangeCode(code: String) = codes.remove(code)

        override fun saveSession(session: Session) {
            sessions[session.id] = session
        }

        override fun session(id: String) = sessions[id]

        override fun deleteSession(id: String) {
            sessions.remove(id)
        }
    }

    private class MovableClock(
        var now: Instant,
    ) : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC

        override fun withZone(zone: ZoneId): Clock = this

        override fun instant(): Instant = now
    }

    private companion object {
        const val REDIRECT = "http://127.0.0.1:8081/api/v1/auth/callback"
    }
}
