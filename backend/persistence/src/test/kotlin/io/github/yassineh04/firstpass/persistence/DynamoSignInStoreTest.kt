package io.github.yassineh04.firstpass.persistence

import io.github.yassineh04.firstpass.core.auth.ExchangeCode
import io.github.yassineh04.firstpass.core.auth.GitHubUser
import io.github.yassineh04.firstpass.core.auth.PendingSignIn
import io.github.yassineh04.firstpass.core.auth.RepoPermission
import io.github.yassineh04.firstpass.core.auth.Session
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.time.Duration

class DynamoSignInStoreTest {
    private val table = DynamoLocal.freshTable()
    private val store = DynamoSignInStore(table)

    @Test
    fun `gives a pending sign-in back once, with its PKCE secret, and keeps it 10 minutes for TTL`() {
        val pending = PendingSignIn("state-1", "verifier-1", "/repos/7", T0.plus(Duration.ofMinutes(10)))
        store.savePendingSignIn(pending)

        table.items("OAUTH#state-1").single().long("expiresAt") shouldBe pending.expiresAt.epochSecond
        store.takePendingSignIn("state-1") shouldBe pending
        store.takePendingSignIn("state-1").shouldBeNull()
        store.takePendingSignIn("unknown").shouldBeNull()
        table.items("OAUTH#state-1").shouldBeEmpty()
    }

    @Test
    fun `gives an exchange code back once`() {
        val exchange = ExchangeCode("code-1", "session-1", T0.plusSeconds(60))
        store.saveExchangeCode(exchange)

        store.takeExchangeCode("code-1") shouldBe exchange
        store.takeExchangeCode("code-1").shouldBeNull()
    }

    @Test
    fun `saves and reads back a session with its installations and permissions, until sign-out`() {
        val session =
            Session(
                id = "session-1",
                user = GitHubUser(5, "octocat", "https://avatars.example/5"),
                installationIds = setOf(42, 43),
                repoPermissions = mapOf(7L to RepoPermission.ADMIN, 9L to RepoPermission.READ),
                expiresAt = T0.plus(Duration.ofHours(1)),
            )
        store.saveSession(session)
        store.saveSession(
            session.copy(
                id = "session-2",
                user = GitHubUser(6, "hubot", null),
                installationIds = emptySet(),
                repoPermissions = emptyMap(),
            ),
        )

        store.session("session-1") shouldBe session
        store.session("session-2") shouldBe
            Session("session-2", GitHubUser(6, "hubot", null), emptySet(), emptyMap(), session.expiresAt)
        table.items("SESSION#session-1").single().long("expiresAt") shouldBe session.expiresAt.epochSecond

        store.deleteSession("session-1")

        store.session("session-1").shouldBeNull()
    }
}
