package io.github.yassineh04.firstpass.github

import com.github.tomakehurst.wiremock.WireMockServer
import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.equalTo
import com.github.tomakehurst.wiremock.client.WireMock.get
import com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.post
import com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo
import com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo
import com.github.tomakehurst.wiremock.core.WireMockConfiguration.options
import io.github.yassineh04.firstpass.core.auth.AccessibleInstallation
import io.github.yassineh04.firstpass.core.auth.AccessibleRepository
import io.github.yassineh04.firstpass.core.auth.GitHubUser
import io.github.yassineh04.firstpass.core.auth.RepoPermission
import io.github.yassineh04.firstpass.core.auth.UserToken
import io.github.yassineh04.firstpass.core.webhook.RepositoryRef
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.net.URI
import java.net.URLDecoder
import java.time.Instant

class GitHubUserClientTest {
    private val server = WireMockServer(options().dynamicPort())
    private val credentials = UserAuthCredentials("Iv1.test-client", "test-client-secret")
    private val redirect = "http://127.0.0.1:8081/api/v1/auth/callback"
    private val token = UserToken("ghu_test")
    private var credentialReads = 0
    private lateinit var client: GitHubUserClient

    @BeforeEach
    fun start() {
        server.start()
        val base = URI.create(server.baseUrl())
        val http = GitHubHttp(base, MovableClock(Instant.parse("2026-12-11T10:00:00Z")), { })
        client =
            GitHubUserClient(http, {
                credentialReads++
                credentials
            }, webBaseUrl = base)
    }

    @AfterEach
    fun stop() = server.stop()

    @Test
    fun `sends the user to the authorization page with the state and the S256 challenge`() {
        val url = URI.create(client.authorizeUrl("state 1", "challenge-1", redirect))

        url.path shouldBe "/login/oauth/authorize"
        parameters(url) shouldBe
            mapOf(
                "client_id" to "Iv1.test-client",
                "redirect_uri" to redirect,
                "state" to "state 1",
                "code_challenge" to "challenge-1",
                "code_challenge_method" to "S256",
            )
    }

    @Test
    fun `reads the credentials when a call needs them, not when the client is built`() {
        credentialReads shouldBe 0

        client.authorizeUrl("state-1", "challenge-1", redirect)

        credentialReads shouldBe 1
    }

    @Test
    fun `trades the code and its verifier for a user token, asking for JSON`() {
        server.stubFor(
            post(urlPathEqualTo("/login/oauth/access_token"))
                .willReturn(aResponse().withBody("""{"access_token":"ghu_new","token_type":"bearer","scope":""}""")),
        )

        client.exchangeCode("code-1", "verifier-1", redirect).value shouldBe "ghu_new"

        val sent = server.allServeEvents.single().request
        sent.getHeader("Accept") shouldBe "application/json"
        parameters(URI.create(sent.absoluteUrl)) shouldBe
            mapOf(
                "client_id" to "Iv1.test-client",
                "client_secret" to "test-client-secret",
                "code" to "code-1",
                "redirect_uri" to redirect,
                "code_verifier" to "verifier-1",
            )
    }

    @Test
    fun `reports a refused code by its error code only, and never retries it`() {
        server.stubFor(
            post(urlPathEqualTo("/login/oauth/access_token"))
                .willReturn(
                    aResponse().withBody("""{"error":"bad_verification_code","error_description":"Expired."}"""),
                ),
        )

        val error = shouldThrow<GitHubApiException> { client.exchangeCode("used", "verifier-1", redirect) }

        error.message shouldContain "bad_verification_code"
        error.message shouldNotContain "test-client-secret"
        server.verify(1, postRequestedFor(urlPathEqualTo("/login/oauth/access_token")))
    }

    @Test
    fun `fails without retrying when the exchange answers with a server error`() {
        server.stubFor(post(urlPathEqualTo("/login/oauth/access_token")).willReturn(aResponse().withStatus(502)))

        shouldThrow<GitHubApiException> { client.exchangeCode("code-1", "verifier-1", redirect) }.status shouldBe 502
        server.verify(1, postRequestedFor(urlPathEqualTo("/login/oauth/access_token")))
    }

    @Test
    fun `reads the signed-in user with the user's token`() {
        server.stubFor(
            get("/user").willReturn(
                aResponse().withBody("""{"id": 5, "login": "octocat", "avatar_url": "https://avatars.test/5"}"""),
            ),
        )

        client.user(token) shouldBe GitHubUser(5, "octocat", "https://avatars.test/5")
        server.verify(getRequestedFor(urlEqualTo("/user")).withHeader("Authorization", equalTo("Bearer ghu_test")))
    }

    @Test
    fun `reads every page of installations and repositories, with the user's permission on each repository`() {
        val base = server.baseUrl()
        server.stubFor(
            get(urlEqualTo("/user/installations?per_page=100")).willReturn(
                aResponse()
                    .withHeader("link", "<$base/user/installations?per_page=100&page=2>; rel=\"next\"")
                    .withBody("""{"total_count": 2, "installations": [{"id": 42, "account": {"login": "octo"}}]}"""),
            ),
        )
        server.stubFor(
            get(urlEqualTo("/user/installations?per_page=100&page=2")).willReturn(
                aResponse().withBody(
                    """{"total_count": 2, "installations": [{"id": 43, "account": {"slug": "corp"}}]}""",
                ),
            ),
        )
        server.stubFor(
            get(urlEqualTo("/user/installations/42/repositories?per_page=100")).willReturn(
                aResponse().withBody(
                    """
                    {"total_count": 3, "repositories": [
                      {"id": 7, "full_name": "octo/app", "private": true,
                       "permissions": {"admin": true, "maintain": true, "push": true, "triage": true, "pull": true}},
                      {"id": 8, "full_name": "octo/docs", "private": false,
                       "permissions": {"admin": false, "push": false, "pull": true}},
                      {"id": 9, "full_name": "octo/hidden", "private": true,
                       "permissions": {"admin": false, "push": false, "pull": false}}
                    ]}
                    """.trimIndent(),
                ),
            ),
        )
        server.stubFor(
            get(urlEqualTo("/user/installations/43/repositories?per_page=100")).willReturn(
                aResponse().withBody(
                    """
                    {"total_count": 1, "repositories": [{"id": 10, "full_name": "corp/api", "private": true,
                     "permissions": {"admin": false, "maintain": true, "push": false, "pull": true}}]}
                    """.trimIndent(),
                ),
            ),
        )

        client.accessibleInstallations(token) shouldContainExactly
            listOf(
                AccessibleInstallation(
                    42,
                    "octo",
                    listOf(
                        AccessibleRepository(RepositoryRef(7, "octo/app", private = true), RepoPermission.ADMIN),
                        AccessibleRepository(RepositoryRef(8, "octo/docs", private = false), RepoPermission.READ),
                    ),
                ),
                AccessibleInstallation(
                    43,
                    "corp",
                    listOf(AccessibleRepository(RepositoryRef(10, "corp/api", private = true), RepoPermission.WRITE)),
                ),
            )
        server.allServeEvents.forEach { it.request.getHeader("Authorization") shouldBe "Bearer ghu_test" }
    }

    @Test
    fun `never prints the client secret`() {
        credentials.toString() shouldNotContain "test-client-secret"
    }

    private fun parameters(uri: URI): Map<String, String> =
        uri.rawQuery.split('&').associate {
            URLDecoder.decode(it.substringBefore('='), Charsets.UTF_8) to
                URLDecoder.decode(it.substringAfter('='), Charsets.UTF_8)
        }
}
