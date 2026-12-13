package io.github.yassineh04.firstpass.github

import io.github.yassineh04.firstpass.core.auth.AccessibleInstallation
import io.github.yassineh04.firstpass.core.auth.AccessibleRepository
import io.github.yassineh04.firstpass.core.auth.GitHubUser
import io.github.yassineh04.firstpass.core.auth.GitHubUserPort
import io.github.yassineh04.firstpass.core.auth.RepoPermission
import io.github.yassineh04.firstpass.core.auth.UserToken
import tools.jackson.core.JacksonException
import tools.jackson.databind.JsonNode
import java.io.IOException
import java.net.HttpURLConnection.HTTP_OK
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toJavaDuration

/** The OAuth client of the GitHub App: the client ID, and the client secret that never leaves the server. */
class UserAuthCredentials(
    val clientId: String,
    val clientSecret: String,
) {
    override fun toString(): String = "UserAuthCredentials(clientId=$clientId, clientSecret=****)"
}

/**
 * The sign-in calls of design 9, made for the user: GitHub's authorization page, the code
 * exchange, then the REST API with the user's token (checked in GitHub's docs on 2026-12-11).
 * The token exchange is never retried: a code can be traded only once. [credentials] are read
 * when a call needs them: in Lambda, they come from SSM Parameter Store on first use.
 */
class GitHubUserClient(
    private val http: GitHubHttp,
    private val credentials: () -> UserAuthCredentials,
    private val webBaseUrl: URI = URI.create("https://github.com"),
    private val client: HttpClient = HttpClient.newHttpClient(),
) : GitHubUserPort {
    override fun authorizeUrl(
        state: String,
        codeChallenge: String,
        redirectUri: String,
    ): String =
        web("/login/oauth/authorize") +
            query(
                "client_id" to credentials().clientId,
                "redirect_uri" to redirectUri,
                "state" to state,
                "code_challenge" to codeChallenge,
                "code_challenge_method" to "S256",
            )

    /** GitHub documents query parameters for this POST, and answers in JSON when asked to. */
    override fun exchangeCode(
        code: String,
        codeVerifier: String,
        redirectUri: String,
    ): UserToken {
        val oauth = credentials()
        val uri =
            web("/login/oauth/access_token") +
                query(
                    "client_id" to oauth.clientId,
                    "client_secret" to oauth.clientSecret,
                    "code" to code,
                    "redirect_uri" to redirectUri,
                    "code_verifier" to codeVerifier,
                )
        val request =
            HttpRequest
                .newBuilder(URI.create(uri))
                .timeout(TIMEOUT.toJavaDuration())
                .header("Accept", "application/json")
                .header("User-Agent", USER_AGENT)
                .POST(HttpRequest.BodyPublishers.noBody())
                .build()
        val response =
            try {
                client.send(request, HttpResponse.BodyHandlers.ofString())
            } catch (error: IOException) {
                val reason = error.message ?: error.javaClass.simpleName
                throw GitHubApiException(0, "GitHub could not be reached: $reason", error)
            }
        return tokenOf(response.statusCode(), response.body())
    }

    override fun user(token: UserToken): GitHubUser {
        val response = http.get("/user", bearer(token))
        if (response.status != HTTP_OK) throw response.failure("GET /user")
        val json = response.json()
        return GitHubUser(json.long("id"), json.text("login"), json.textOrNull("avatar_url"))
    }

    override fun accessibleInstallations(token: UserToken): List<AccessibleInstallation> =
        http.getAll("/user/installations?per_page=$PAGE_SIZE", bearer(token)) { it.items("installations") }.map {
            val id = it.long("id")
            AccessibleInstallation(id, accountOf(it), repositories(id, token))
        }

    /** The repositories of one installation the user can reach; one without any permission is left out. */
    private fun repositories(
        installationId: Long,
        token: UserToken,
    ): List<AccessibleRepository> =
        http
            .getAll("/user/installations/$installationId/repositories?per_page=$PAGE_SIZE", bearer(token)) {
                it.items("repositories")
            }.mapNotNull { repository ->
                permissionOf(repository)?.let { AccessibleRepository(repositoryOf(repository), it) }
            }

    /**
     * The token from GitHub's answer. GitHub reports a refused code as an `error` field in the JSON
     * body; only its code goes into the message, never the body, which may hold a token.
     */
    private fun tokenOf(
        status: Int,
        body: String,
    ): UserToken {
        val json =
            try {
                JSON.readTree(body)
            } catch (_: JacksonException) {
                null
            }
        val error = json?.textOrNull("error")
        val token = json?.textOrNull("access_token")
        if (error != null) throw GitHubApiException(status, "The code exchange was refused: ${error.take(MAX_ERROR)}")
        if (status != HTTP_OK || token.isNullOrBlank()) {
            throw GitHubApiException(status, "The code exchange failed with HTTP $status")
        }
        return UserToken(token)
    }

    private fun bearer(token: UserToken) = "Bearer ${token.value}"

    private fun web(path: String) = webBaseUrl.toString().trimEnd('/') + path

    private fun query(vararg parameters: Pair<String, String>) =
        parameters.joinToString("&", prefix = "?") { (name, value) -> "$name=${encode(value)}" }

    private companion object {
        const val PAGE_SIZE = 100
        const val USER_AGENT = "FirstPass"
        const val MAX_ERROR = 100
        val TIMEOUT = 30.seconds
    }
}

/** An organization or a user has a login; an enterprise account has a slug instead. */
private fun accountOf(installation: JsonNode): String =
    installation.textOrNull("account.login") ?: installation.textOrNull("account.slug").orEmpty()

private fun permissionOf(repository: JsonNode): RepoPermission? =
    RepoPermission.of(
        admin = repository.flag("permissions.admin"),
        maintain = repository.flag("permissions.maintain"),
        push = repository.flag("permissions.push"),
        triage = repository.flag("permissions.triage"),
        pull = repository.flag("permissions.pull"),
    )

private fun JsonNode.items(field: String): List<JsonNode> = path(field).values().toList()

private fun encode(value: String) = URLEncoder.encode(value, Charsets.UTF_8)
