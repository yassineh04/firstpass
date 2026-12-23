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
import io.github.yassineh04.firstpass.core.dashboard.DashboardStore
import io.github.yassineh04.firstpass.core.dashboard.MetricsReader
import io.github.yassineh04.firstpass.core.dashboard.ReviewCounts
import io.github.yassineh04.firstpass.core.dashboard.ReviewHistoryStore
import io.github.yassineh04.firstpass.core.dashboard.RunCursor
import io.github.yassineh04.firstpass.core.dashboard.RunPage
import io.github.yassineh04.firstpass.core.dashboard.SettingsEditorStore
import io.github.yassineh04.firstpass.core.store.DailyMetrics
import io.github.yassineh04.firstpass.core.store.FileSettingsSnapshot
import io.github.yassineh04.firstpass.core.store.FindingRecord
import io.github.yassineh04.firstpass.core.store.InstallationRecord
import io.github.yassineh04.firstpass.core.store.RepositoryRecord
import io.github.yassineh04.firstpass.core.store.ReviewRunRecord
import io.github.yassineh04.firstpass.core.store.SavedSettings
import io.github.yassineh04.firstpass.core.webhook.RepositoryRef
import io.github.yassineh04.firstpass.github.GitHubApiException
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.BeforeEach
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.security.oauth2.jose.jws.MacAlgorithm
import org.springframework.security.oauth2.jwt.JwsHeader
import org.springframework.security.oauth2.jwt.JwtClaimsSet
import org.springframework.security.oauth2.jwt.JwtEncoderParameters
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder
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
import java.time.Instant
import java.time.LocalDate
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import javax.crypto.spec.SecretKeySpec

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

    @TestBean
    lateinit var dashboardStore: DashboardStore

    @TestBean
    lateinit var reviewCounts: ReviewCounts

    @TestBean
    lateinit var settingsEditorStore: SettingsEditorStore

    @TestBean
    lateinit var reviewHistoryStore: ReviewHistoryStore

    @TestBean
    lateinit var metricsReader: MetricsReader

    protected lateinit var mvc: MockMvc
    protected val json: JsonMapper = JsonMapper.builder().build()
    protected val github get() = gitHubUsers as FakeGitHubUsers
    protected val store get() = signInStore as MemorySignInStore
    protected val dashboard get() = dashboardStore as MemoryDashboardStore
    protected val counts get() = reviewCounts as MemoryReviewCounts
    protected val repositorySettings get() = settingsEditorStore as MemorySettingsEditorStore
    protected val history get() = reviewHistoryStore as MemoryReviewHistoryStore
    protected val metrics get() = metricsReader as MemoryMetricsReader

    @BeforeEach
    fun setUpMvc() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply<DefaultMockMvcBuilder>(springSecurity()).build()
        github.failing = false
        github.redirects.clear()
        dashboard.clear()
        counts.reviews.clear()
        repositorySettings.saved.clear()
        repositorySettings.files.clear()
        history.runs.clear()
        history.findings.clear()
        metrics.days.clear()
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

    /** A token for [session], stored as if the user had signed in with these installations and permissions. */
    protected fun tokenFor(session: Session): String {
        store.saveSession(session)
        return sign(signingKey, claims(session.id, session.user.id.toString(), expiresAt = session.expiresAt))
    }

    protected fun claims(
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

    protected fun sign(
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

    /** Checks that [response] is a Problem Details document with [status] and the stable [code]. */
    protected fun problem(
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

        @JvmStatic
        fun dashboardStore(): DashboardStore = MemoryDashboardStore()

        @JvmStatic
        fun reviewCounts(): ReviewCounts = MemoryReviewCounts()

        @JvmStatic
        fun settingsEditorStore(): SettingsEditorStore = MemorySettingsEditorStore()

        @JvmStatic
        fun reviewHistoryStore(): ReviewHistoryStore = MemoryReviewHistoryStore()

        @JvmStatic
        fun metricsReader(): MetricsReader = MemoryMetricsReader()

        /** The signing key of this test run, drawn once, so that tests can also sign tokens of their own. */
        val signingKey: ByteArray = ByteArray(32).also(SecureRandom()::nextBytes)

        @JvmStatic
        @DynamicPropertySource
        fun settings(registry: DynamicPropertyRegistry) {
            registry.add("firstpass.session.signing-key") { Base64.getEncoder().encodeToString(signingKey) }
            // Not credentials: GitHub is a fake, which never receives them.
            registry.add("firstpass.github.client-id") { "Iv1.test-client" }
            registry.add("firstpass.github.client-secret") { "test-client-secret" }
        }
    }
}

/** GitHub for user 5, octocat, admin of octo/app in installation 42. */
class FakeGitHubUsers : GitHubUserPort {
    var failing = false

    /** The callback URL of each call, as GitHub would compare it with the registered one. */
    val redirects = CopyOnWriteArrayList<String>()

    override fun authorizeUrl(
        state: String,
        codeChallenge: String,
        redirectUri: String,
    ): String {
        redirects += redirectUri
        return "https://github.test/login/oauth/authorize?state=$state&code_challenge=$codeChallenge"
    }

    override fun exchangeCode(
        code: String,
        codeVerifier: String,
        redirectUri: String,
    ): UserToken {
        redirects += redirectUri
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

/** Installations and repositories in memory; a status is only saved for a recorded repository. */
class MemoryDashboardStore : DashboardStore {
    val installations = ConcurrentHashMap<Long, InstallationRecord>()
    val repositories = ConcurrentHashMap<Long, RepositoryRecord>()

    fun clear() {
        installations.clear()
        repositories.clear()
    }

    override fun installations(installationIds: Collection<Long>) = installationIds.mapNotNull(installations::get)

    override fun repositories(installationId: Long) = repositories.values.filter { it.installationId == installationId }

    override fun repository(repoId: Long) = repositories[repoId]

    override fun saveStatus(repository: RepositoryRecord): Boolean =
        repositories.computeIfPresent(repository.repository.id) { _, known ->
            known.copy(
                enabled = repository.enabled,
                consentBy = repository.consentBy ?: known.consentBy,
                consentAt = repository.consentAt ?: known.consentAt,
            )
        } != null
}

/** Today's review counters, by installation; the day is not checked here, core's tests do it. */
class MemoryReviewCounts : ReviewCounts {
    val reviews = ConcurrentHashMap<Long, Int>()

    override fun reviews(
        installationIds: Collection<Long>,
        day: String,
    ) = installationIds.mapNotNull { id -> reviews[id]?.let { id to it } }.toMap()
}

/** The dashboard settings and the copies of the file, in memory, by repository id. */
class MemorySettingsEditorStore : SettingsEditorStore {
    val saved = ConcurrentHashMap<Long, SavedSettings>()
    val files = ConcurrentHashMap<Long, FileSettingsSnapshot>()

    override fun saved(repoId: Long) = saved[repoId]

    override fun save(
        repoId: Long,
        settings: SavedSettings,
    ) {
        saved[repoId] = settings
    }

    override fun fileSettings(repoId: Long) = files[repoId]
}

/** Review runs and findings in memory; a full page has a next cursor, as with DynamoDB. */
class MemoryReviewHistoryStore : ReviewHistoryStore {
    val runs = CopyOnWriteArrayList<ReviewRunRecord>()
    val findings = ConcurrentHashMap<String, List<FindingRecord>>()

    override fun runs(
        repoId: Long,
        after: RunCursor?,
        limit: Int,
    ): RunPage {
        val newestFirst = runs.filter { it.repoId == repoId }.sortedByDescending { it.receivedAt }
        val start = if (after == null) 0 else newestFirst.indexOfFirst { RunCursor.of(it) == after } + 1
        val page = newestFirst.drop(start).take(limit)
        return RunPage(page, page.lastOrNull()?.takeIf { page.size == limit }?.let(RunCursor::of))
    }

    override fun run(runId: String) = runs.find { it.runId == runId }

    override fun findings(runId: String) = findings[runId].orEmpty()
}

/** Daily counters in memory, by repository id. */
class MemoryMetricsReader : MetricsReader {
    val days = ConcurrentHashMap<Long, List<DailyMetrics>>()

    override fun days(
        repoId: Long,
        from: LocalDate,
        to: LocalDate,
    ) = days[repoId].orEmpty().filter { it.day in from..to }
}
