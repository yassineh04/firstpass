package io.github.yassineh04.firstpass.api

import io.github.yassineh04.firstpass.core.auth.AccessibleInstallation
import io.github.yassineh04.firstpass.core.auth.AccessibleRepository
import io.github.yassineh04.firstpass.core.auth.ExchangeCode
import io.github.yassineh04.firstpass.core.auth.GitHubUser
import io.github.yassineh04.firstpass.core.auth.GitHubUserPort
import io.github.yassineh04.firstpass.core.auth.PendingSignIn
import io.github.yassineh04.firstpass.core.auth.RepoPermission
import io.github.yassineh04.firstpass.core.auth.Session
import io.github.yassineh04.firstpass.core.auth.SignInStore
import io.github.yassineh04.firstpass.core.auth.UserToken
import io.github.yassineh04.firstpass.core.webhook.RepositoryRef
import io.github.yassineh04.firstpass.github.GitHubApiException
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.BeforeEach
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.context.bean.override.convention.TestBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.setup.DefaultMockMvcBuilder
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.web.context.WebApplicationContext
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.net.URI
import java.net.URLDecoder
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap

/**
 * The whole Spring application with its security filters, requests sent in memory (MockMvc). GitHub
 * and DynamoDB are replaced by fakes, and the signing key is drawn for each run: no secret is written.
 */
@SpringBootTest
abstract class ApiTest {
    @Autowired
    lateinit var context: WebApplicationContext

    @TestBean
    lateinit var gitHubUsers: GitHubUserPort

    @TestBean
    lateinit var signInStore: SignInStore

    protected lateinit var mvc: MockMvc
    protected val json: JsonMapper = JsonMapper.builder().build()
    protected val github get() = gitHubUsers as FakeGitHubUsers
    protected val store get() = signInStore as MemorySignInStore

    @BeforeEach
    fun setUpMvc() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply<DefaultMockMvcBuilder>(springSecurity()).build()
        github.failing = false
    }

    /** The state GitHub would send back: the one in the authorization URL the API redirected to. */
    protected fun startSignIn(returnTo: String? = null): String {
        val request = get("/api/v1/auth/login").apply { if (returnTo != null) param("returnTo", returnTo) }
        val response = mvc.perform(request).andReturn().response
        response.status shouldBe 302
        return query(URI.create(response.getHeader(HttpHeaders.LOCATION)!!).rawQuery).getValue("state")
    }

    /** The parameters of the dashboard route the callback redirected to (`/#/auth?...`). */
    protected fun callback(vararg parameters: Pair<String, String>): Map<String, String> {
        val request = get("/api/v1/auth/callback").apply { parameters.forEach { (name, value) -> param(name, value) } }
        val response = mvc.perform(request).andReturn().response
        response.status shouldBe 302
        val location = response.getHeader(HttpHeaders.LOCATION)!!
        location.substringBefore('?') shouldBe "http://localhost:5173/#/auth"
        return query(location.substringAfter('?'))
    }

    protected fun exchange(code: String) =
        mvc
            .perform(
                post("/api/v1/auth/exchange")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(json.writeValueAsString(mapOf("code" to code))),
            ).andReturn()
            .response

    /** Signs in through the whole flow and returns the session token. */
    protected fun signIn(): String {
        val state = startSignIn()
        val code = callback("code" to "github-code", "state" to state).getValue("code")
        return body(exchange(code).contentAsString).path("token").asString()
    }

    protected fun body(content: String): JsonNode = json.readTree(content)

    private fun query(raw: String): Map<String, String> =
        raw.split('&').associate {
            URLDecoder.decode(it.substringBefore('='), Charsets.UTF_8) to
                URLDecoder.decode(it.substringAfter('='), Charsets.UTF_8)
        }

    companion object {
        @JvmStatic
        fun gitHubUsers(): GitHubUserPort = FakeGitHubUsers()

        @JvmStatic
        fun signInStore(): SignInStore = MemorySignInStore()

        /** The signing key of this test run, drawn once, so that tests can also sign tokens of their own. */
        val signingKey: ByteArray = ByteArray(32).also(SecureRandom()::nextBytes)

        @JvmStatic
        @DynamicPropertySource
        fun settings(registry: DynamicPropertyRegistry) {
            registry.add("firstpass.session.signing-key") { Base64.getEncoder().encodeToString(signingKey) }
        }
    }
}

/** GitHub for user 5, octocat, admin of octo/app in installation 42. */
class FakeGitHubUsers : GitHubUserPort {
    var failing = false

    override fun authorizeUrl(
        state: String,
        codeChallenge: String,
        redirectUri: String,
    ) = "https://github.test/login/oauth/authorize?state=$state&code_challenge=$codeChallenge"

    override fun exchangeCode(
        code: String,
        codeVerifier: String,
        redirectUri: String,
    ): UserToken {
        if (failing) throw GitHubApiException(502, "GET /user failed with HTTP 502")
        return UserToken("ghu_for_$code")
    }

    override fun user(token: UserToken) = GitHubUser(5, "octocat", "https://avatars.test/5")

    override fun accessibleInstallations(token: UserToken) =
        listOf(
            AccessibleInstallation(
                42,
                "octo",
                listOf(AccessibleRepository(RepositoryRef(7, "octo/app", private = true), RepoPermission.ADMIN)),
            ),
        )
}

class MemorySignInStore : SignInStore {
    val pending = ConcurrentHashMap<String, PendingSignIn>()
    private val codes = ConcurrentHashMap<String, ExchangeCode>()
    val sessions = ConcurrentHashMap<String, Session>()

    override fun savePendingSignIn(pending: PendingSignIn) {
        this.pending[pending.state] = pending
    }

    override fun takePendingSignIn(state: String): PendingSignIn? = pending.remove(state)

    override fun saveExchangeCode(exchange: ExchangeCode) {
        codes[exchange.code] = exchange
    }

    override fun takeExchangeCode(code: String): ExchangeCode? = codes.remove(code)

    override fun saveSession(session: Session) {
        sessions[session.id] = session
    }

    override fun session(id: String): Session? = sessions[id]

    override fun deleteSession(id: String) {
        sessions.remove(id)
    }
}
