package io.github.yassineh04.firstpass.api.auth

import io.github.yassineh04.firstpass.api.ApiProblem
import io.github.yassineh04.firstpass.api.ApiProperties
import io.github.yassineh04.firstpass.api.ProblemCodes
import io.github.yassineh04.firstpass.core.auth.GitHubUser
import io.github.yassineh04.firstpass.core.auth.Session
import io.github.yassineh04.firstpass.core.auth.SignInResult
import io.github.yassineh04.firstpass.core.auth.SignInService
import io.github.yassineh04.firstpass.github.GitHubApiException
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.net.URI
import java.net.URLEncoder
import java.time.Instant

/** The signed-in user, as the dashboard shows them; language and theme stay in the browser. */
data class Profile(
    val id: Long,
    val login: String,
    val avatarUrl: String?,
) {
    companion object {
        fun of(user: GitHubUser) = Profile(user.id, user.login, user.avatarUrl)
    }
}

/** The one-time code the dashboard received in its address, after the sign-in. */
data class ExchangeRequest(
    val code: String,
)

/** The session token for the Authorization header, kept in memory by the dashboard (ADR 0006). */
data class SignedIn(
    val token: String,
    val tokenType: String,
    val expiresAt: Instant,
    val user: Profile,
)

/**
 * The sign-in routes of design 9. The browser goes to GitHub and back, then to the dashboard with
 * a one-time code in the hash route (`/#/auth?code=...`), or with an error the dashboard explains.
 */
@RestController
@RequestMapping("/api/v1")
class AuthController(
    private val signIn: SignInService,
    private val tokens: SessionTokens,
    private val properties: ApiProperties,
) {
    private val log = LoggerFactory.getLogger(AuthController::class.java)

    /** Sends the browser to GitHub; [returnTo] is a dashboard route, anything else becomes /repos. */
    @GetMapping("/auth/login")
    fun login(
        @RequestParam(required = false) returnTo: String?,
    ): ResponseEntity<Void> = redirect(signIn.start(returnTo))

    /** Where GitHub sends the browser back, with a code and the state, or with an error. */
    @GetMapping("/auth/callback")
    fun callback(
        @RequestParam(required = false) code: String?,
        @RequestParam(required = false) state: String?,
        @RequestParam(required = false) error: String?,
    ): ResponseEntity<Void> {
        val target =
            try {
                when (val result = signIn.complete(code, state, error)) {
                    is SignInResult.SignedIn -> dashboard("code" to result.exchangeCode, "returnTo" to result.returnTo)
                    is SignInResult.Failed -> dashboard("error" to result.reason.name.lowercase())
                }
            } catch (failure: GitHubApiException) {
                log.warn("The sign-in could not finish: {}", failure.message)
                dashboard("error" to ProblemCodes.GITHUB_UNAVAILABLE)
            }
        return redirect(target)
    }

    /** Trades the one-time code for the session token; a code works once, within 60 seconds. */
    @PostMapping("/auth/exchange")
    fun exchange(
        @RequestBody request: ExchangeRequest,
    ): SignedIn {
        val session =
            signIn.exchange(request.code)
                ?: throw ApiProblem(
                    HttpStatus.BAD_REQUEST,
                    ProblemCodes.INVALID_EXCHANGE_CODE,
                    "The code is unknown, already used or expired: sign in again.",
                )
        return SignedIn(tokens.issue(session), BEARER, session.expiresAt, Profile.of(session.user))
    }

    /** Ends the session: its token stops working at once. */
    @PostMapping("/auth/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun logout(
        @AuthenticationPrincipal session: Session,
    ) {
        signIn.signOut(session.id)
    }

    @GetMapping("/me")
    fun me(
        @AuthenticationPrincipal session: Session,
    ): Profile = Profile.of(session.user)

    private fun dashboard(vararg parameters: Pair<String, String>): String {
        val query = parameters.joinToString("&") { (name, value) -> "$name=${encode(value)}" }
        return "${properties.dashboardOrigin.trimEnd('/')}/#/auth?$query"
    }

    private fun encode(value: String) = URLEncoder.encode(value, Charsets.UTF_8)

    private fun redirect(location: String): ResponseEntity<Void> =
        ResponseEntity.status(HttpStatus.FOUND).location(URI.create(location)).build()

    private companion object {
        const val BEARER = "Bearer"
    }
}
