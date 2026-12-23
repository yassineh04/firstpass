package io.github.yassineh04.firstpass.api

import io.github.yassineh04.firstpass.github.GitHubApiException
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.LoggerFactory
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.HttpStatusCode
import org.springframework.http.MediaType
import org.springframework.http.ProblemDetail
import org.springframework.http.ResponseEntity
import org.springframework.security.access.AccessDeniedException
import org.springframework.security.core.AuthenticationException
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint
import org.springframework.security.web.AuthenticationEntryPoint
import org.springframework.security.web.access.AccessDeniedHandler
import org.springframework.stereotype.Component
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.context.request.WebRequest
import org.springframework.web.filter.OncePerRequestFilter
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler
import tools.jackson.databind.json.JsonMapper

/** The stable codes of the API's errors, in the `code` member of each Problem Details document. */
object ProblemCodes {
    const val BAD_REQUEST = "bad_request"
    const val UNAUTHENTICATED = "unauthenticated"
    const val FORBIDDEN = "forbidden"
    const val NOT_FOUND = "not_found"
    const val METHOD_NOT_ALLOWED = "method_not_allowed"
    const val UNSUPPORTED_MEDIA_TYPE = "unsupported_media_type"
    const val INVALID_EXCHANGE_CODE = "invalid_exchange_code"
    const val CONSENT_REQUIRED = "consent_required"
    const val INVALID_SETTINGS = "invalid_settings"
    const val INVALID_CURSOR = "invalid_cursor"
    const val INVALID_DAYS = "invalid_days"
    const val GITHUB_UNAVAILABLE = "github_unavailable"
    const val INTERNAL_ERROR = "internal_error"

    /** The code of an error raised by Spring itself, from its status. */
    fun of(status: HttpStatusCode): String =
        when (status.value()) {
            HttpStatus.BAD_REQUEST.value() -> BAD_REQUEST
            HttpStatus.UNAUTHORIZED.value() -> UNAUTHENTICATED
            HttpStatus.FORBIDDEN.value() -> FORBIDDEN
            HttpStatus.NOT_FOUND.value() -> NOT_FOUND
            HttpStatus.METHOD_NOT_ALLOWED.value() -> METHOD_NOT_ALLOWED
            HttpStatus.UNSUPPORTED_MEDIA_TYPE.value() -> UNSUPPORTED_MEDIA_TYPE
            else -> if (status.is5xxServerError) INTERNAL_ERROR else BAD_REQUEST
        }
}

/**
 * An error a controller reports on purpose, with its status, its stable code, a detail for the
 * developer and, when the client needs more to explain it, extra members ([properties]).
 */
class ApiProblem(
    val status: HttpStatus,
    val code: String,
    detail: String,
    val properties: Map<String, Any> = emptyMap(),
) : RuntimeException(detail)

/**
 * Every error of the controllers as Problem Details with a stable code: Spring's own errors (unknown
 * route, unreadable body...), the errors of FirstPass, and unexpected failures, whose detail is
 * never sent to the client.
 */
@RestControllerAdvice
class ApiExceptionHandler : ResponseEntityExceptionHandler() {
    private val log = LoggerFactory.getLogger(ApiExceptionHandler::class.java)

    @ExceptionHandler(ApiProblem::class)
    fun problem(error: ApiProblem): ResponseEntity<ProblemDetail> =
        respond(error.status, error.code, error.message, error.properties)

    @ExceptionHandler(GitHubApiException::class)
    fun gitHub(error: GitHubApiException): ResponseEntity<ProblemDetail> {
        log.warn("A GitHub call failed: {}", error.message)
        return respond(HttpStatus.BAD_GATEWAY, ProblemCodes.GITHUB_UNAVAILABLE, "GitHub did not answer as expected.")
    }

    @ExceptionHandler(Exception::class)
    fun unexpected(error: Exception): ResponseEntity<ProblemDetail> {
        log.error("Unexpected error", error)
        return respond(HttpStatus.INTERNAL_SERVER_ERROR, ProblemCodes.INTERNAL_ERROR, "Something went wrong.")
    }

    /** Adds the stable code to the Problem Details that Spring writes for its own errors. */
    override fun createResponseEntity(
        body: Any?,
        headers: HttpHeaders,
        statusCode: HttpStatusCode,
        request: WebRequest,
    ): ResponseEntity<Any> {
        if (body is ProblemDetail && body.properties?.containsKey(CODE) != true) {
            body.setProperty(CODE, ProblemCodes.of(statusCode))
        }
        return super.createResponseEntity(body, headers, statusCode, request)
    }

    private fun respond(
        status: HttpStatus,
        code: String,
        detail: String?,
        extra: Map<String, Any> = emptyMap(),
    ): ResponseEntity<ProblemDetail> {
        val problem =
            ProblemDetail.forStatusAndDetail(status, detail).apply {
                extra.forEach { (name, value) -> setProperty(name, value) }
                setProperty(CODE, code)
            }
        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_PROBLEM_JSON).body(problem)
    }

    private companion object {
        const val CODE = "code"
    }
}

/**
 * The answers of Spring Security, before any controller runs, in the same format: 401 when the
 * token is missing, invalid, expired or revoked, with the `WWW-Authenticate: Bearer` header of
 * RFC 6750, 403 when the user may not do what they asked, and 500 when a filter fails.
 */
@Component
class ProblemResponses(
    private val json: JsonMapper,
) : AuthenticationEntryPoint,
    AccessDeniedHandler {
    private val bearer = BearerTokenAuthenticationEntryPoint()

    override fun commence(
        request: HttpServletRequest,
        response: HttpServletResponse,
        error: AuthenticationException,
    ) {
        bearer.commence(request, response, error)
        write(request, response, HttpStatus.UNAUTHORIZED, ProblemCodes.UNAUTHENTICATED, "Sign in again.")
    }

    override fun handle(
        request: HttpServletRequest,
        response: HttpServletResponse,
        error: AccessDeniedException,
    ) {
        write(request, response, HttpStatus.FORBIDDEN, ProblemCodes.FORBIDDEN, "This action is not allowed.")
    }

    /** An unexpected failure before the controllers, such as DynamoDB or SSM not answering. */
    fun failure(
        request: HttpServletRequest,
        response: HttpServletResponse,
    ) {
        write(request, response, HttpStatus.INTERNAL_SERVER_ERROR, ProblemCodes.INTERNAL_ERROR, "Something went wrong.")
    }

    private fun write(
        request: HttpServletRequest,
        response: HttpServletResponse,
        status: HttpStatus,
        code: String,
        detail: String,
    ) {
        val problem =
            mapOf(
                "type" to "about:blank",
                "title" to status.reasonPhrase,
                "status" to status.value(),
                "detail" to detail,
                "instance" to request.requestURI,
                "code" to code,
            )
        response.status = status.value()
        response.contentType = MediaType.APPLICATION_PROBLEM_JSON_VALUE
        json.writeValue(response.outputStream, problem)
    }
}

/**
 * Turns an unexpected failure of the security filters into a 500 Problem Details, with the CORS
 * headers already set, so that the dashboard can read it. Without it, the failure would leave
 * Spring: Tomcat shows its error page on this machine, and in Lambda the adapter answers a bare
 * 502. Its detail is logged, never sent to the client.
 */
class FailureProblemFilter(
    private val problems: ProblemResponses,
) : OncePerRequestFilter() {
    private val log = LoggerFactory.getLogger(FailureProblemFilter::class.java)

    // Any failure, whatever its type: this is the last place where it can become a Problem Details.
    @Suppress("TooGenericExceptionCaught")
    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        chain: FilterChain,
    ) {
        try {
            chain.doFilter(request, response)
        } catch (error: RuntimeException) {
            if (response.isCommitted) throw error
            log.error("Unexpected error before the controllers", error)
            response.resetBuffer()
            problems.failure(request, response)
        }
    }
}
