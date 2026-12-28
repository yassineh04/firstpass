package io.github.yassineh04.firstpass.github

import com.github.tomakehurst.wiremock.WireMockServer
import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.containing
import com.github.tomakehurst.wiremock.client.WireMock.equalTo
import com.github.tomakehurst.wiremock.client.WireMock.get
import com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath
import com.github.tomakehurst.wiremock.client.WireMock.post
import com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo
import com.github.tomakehurst.wiremock.core.WireMockConfiguration.options
import io.github.yassineh04.firstpass.core.finding.CommentSignals
import io.github.yassineh04.firstpass.core.webhook.RepositoryRef
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.maps.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.net.URI
import java.time.Instant

class GitHubFeedbackClientTest {
    private val server = WireMockServer(options().dynamicPort())
    private val sandbox = RepositoryRef(7, "octo/sandbox", private = false)
    private lateinit var client: GitHubFeedbackClient

    @BeforeEach
    fun start() {
        server.start()
        val clock = MovableClock(Instant.parse("2026-11-08T10:00:00Z"))
        val http = GitHubHttp(URI.create(server.baseUrl()), clock, { })
        client =
            GitHubFeedbackClient(
                http,
                InstallationTokens(http, AppCredentials("Iv1.test-client", TestKeys.pair.private), clock),
            )
        server.stubFor(
            post("/app/installations/42/access_tokens")
                .willReturn(
                    aResponse()
                        .withStatus(201)
                        .withBody("""{"token":"ghs_test","expires_at":"2026-11-08T11:00:00Z"}"""),
                ),
        )
    }

    @AfterEach
    fun stop() = server.stop()

    private fun comment(
        id: Long,
        up: Int,
        down: Int,
    ) = """{"id": $id, "path": "src/A.kt", "body": "Text", "reactions": {"url": "https://api.github.com/r",
        "total_count": ${up + down + 1}, "+1": $up, "-1": $down, "laugh": 0, "confused": 0, "heart": 1,
        "hooray": 0, "eyes": 0, "rocket": 0}}"""

    private fun threads(
        nodes: String,
        next: String?,
    ) = """{"data": {"repository": {"pullRequest": {"reviewThreads": {
        "pageInfo": {"hasNextPage": ${next != null}, "endCursor": ${next?.let { "\"$it\"" } ?: "null"}},
        "nodes": [$nodes]}}}}}"""

    private fun thread(
        resolved: Boolean,
        firstCommentId: String,
    ) = """{"isResolved": $resolved, "comments": {"nodes": [{"fullDatabaseId": $firstCommentId}]}}"""

    @Test
    fun `reads the thumbs of every comment and the resolved threads, across the pages of both APIs`() {
        val base = server.baseUrl()
        val comments = "/repos/octo/sandbox/pulls/3/comments?per_page=100"
        server.stubFor(
            get(comments).willReturn(
                aResponse()
                    .withHeader("link", "<$base$comments&page=2>; rel=\"next\"")
                    .withBody("[${comment(900, up = 2, down = 0)}, ${comment(901, up = 0, down = 1)}]"),
            ),
        )
        server.stubFor(
            get("$comments&page=2").willReturn(
                aResponse().withBody(
                    "[${comment(902, up = 0, down = 0)}, ${comment(5_000_000_001, up = 1, down = 1)}]",
                ),
            ),
        )
        // The ids are BigInt values, which GitHub's schema says are encoded as strings; a number is read too.
        server.stubFor(
            post("/graphql")
                .atPriority(5)
                .willReturn(
                    aResponse().withBody(
                        threads("${thread(true, "\"902\"")}, ${thread(false, "\"900\"")}", next = "c1"),
                    ),
                ),
        )
        server.stubFor(
            post("/graphql")
                .atPriority(1)
                .withRequestBody(matchingJsonPath("$.variables.after", equalTo("c1")))
                .willReturn(aResponse().withBody(threads(thread(true, "5000000001"), next = null))),
        )

        client.commentSignals(42, sandbox, 3) shouldContainExactly
            mapOf(
                900L to CommentSignals(thumbsUp = 2, thumbsDown = 0, resolved = false),
                901L to CommentSignals(thumbsUp = 0, thumbsDown = 1, resolved = false),
                902L to CommentSignals(thumbsUp = 0, thumbsDown = 0, resolved = true),
                5_000_000_001L to CommentSignals(thumbsUp = 1, thumbsDown = 1, resolved = true),
            )
        server.verify(
            postRequestedFor(urlEqualTo("/graphql"))
                .withHeader("Authorization", equalTo("Bearer ghs_test"))
                .withRequestBody(matchingJsonPath("$.variables.owner", equalTo("octo")))
                .withRequestBody(matchingJsonPath("$.variables.name", equalTo("sandbox")))
                .withRequestBody(matchingJsonPath("$.variables.number", equalTo("3")))
                .withRequestBody(matchingJsonPath("$.query", containing("reviewThreads(first: 100, after: \$after)"))),
        )
    }

    @Test
    fun `fails when GraphQL answers with errors, so that the job is tried again`() {
        server.stubFor(get("/repos/octo/sandbox/pulls/3/comments?per_page=100").willReturn(aResponse().withBody("[]")))
        server.stubFor(
            post("/graphql").willReturn(
                aResponse().withBody(
                    """{"data": null,
                       "errors": [{"type": "FORBIDDEN", "message": "Resource not accessible by integration"}]}""",
                ),
            ),
        )

        shouldThrow<GitHubApiException> { client.commentSignals(42, sandbox, 3) }.message shouldContain
            "Resource not accessible by integration"
    }

    @Test
    fun `fails when the answer has no pull request, or GitHub refuses the call`() {
        server.stubFor(get("/repos/octo/sandbox/pulls/3/comments?per_page=100").willReturn(aResponse().withBody("[]")))
        server.stubFor(
            post("/graphql").willReturn(aResponse().withBody("""{"data": {"repository": {"pullRequest": null}}}""")),
        )
        shouldThrow<GitHubApiException> { client.commentSignals(42, sandbox, 3) }

        server.stubFor(
            post("/graphql").willReturn(aResponse().withStatus(401).withBody("""{"message": "Bad credentials"}""")),
        )
        shouldThrow<GitHubApiException> { client.commentSignals(42, sandbox, 3) }.status shouldBe 401
    }
}
