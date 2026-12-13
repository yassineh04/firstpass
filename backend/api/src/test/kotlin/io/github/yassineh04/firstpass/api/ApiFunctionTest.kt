package io.github.yassineh04.firstpass.api

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotBeBlank
import org.junit.jupiter.api.Test
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.io.ByteArrayOutputStream

/**
 * The Lambda entry point, as the function URL calls it: an event in the payload format 2.0 (the
 * example of AWS's documentation, checked on 2026-12-13), the answer in the function URL format.
 * Spring starts with the Lambda profile and its real beans: these requests need no secret, so
 * they never reach SSM or DynamoDB.
 */
class ApiFunctionTest {
    private val json = JsonMapper.builder().build()
    private val function = ApiFunction()

    @Test
    fun `answers the health check in the function URL format`() {
        val response = call("GET", "/api/v1/health")

        response.path("statusCode").asInt() shouldBe 200
        response.path("isBase64Encoded").asBoolean() shouldBe false
        header(response, "Content-Type") shouldBe "application/json"
        json.readTree(response.path("body").asString()).let {
            it.path("status").asString() shouldBe "ok"
            it.path("version").asString().shouldNotBeBlank()
        }
    }

    @Test
    fun `asks for a session token with a Problem Details document`() {
        val response = call("GET", "/api/v1/me")

        response.path("statusCode").asInt() shouldBe 401
        header(response, "Content-Type") shouldBe "application/problem+json"
        json.readTree(response.path("body").asString()).path("code").asString() shouldBe ProblemCodes.UNAUTHENTICATED
    }

    @Test
    fun `lets the dashboard on GitHub Pages call the API, and no other origin`() {
        val preflight = mapOf("origin" to "https://yassineh04.github.io", "access-control-request-method" to "GET")
        val allowed = call("OPTIONS", "/api/v1/health", preflight)
        val refused = call("OPTIONS", "/api/v1/health", preflight + ("origin" to "https://attacker.example"))

        allowed.path("statusCode").asInt() shouldBe 200
        header(allowed, "Access-Control-Allow-Origin") shouldBe "https://yassineh04.github.io"
        refused.path("statusCode").asInt() shouldBe 403
        header(refused, "Access-Control-Allow-Origin") shouldBe null
    }

    @Test
    fun `sends the browser back to the dashboard on GitHub Pages, under its path`() {
        // Without a state, the sign-in fails before reaching DynamoDB, GitHub or SSM.
        val response = call("GET", "/api/v1/auth/callback", query = mapOf("error" to "access_denied"))

        response.path("statusCode").asInt() shouldBe 302
        header(response, "Location") shouldBe "https://yassineh04.github.io/firstpass/#/auth?error=invalid_state"
    }

    private fun call(
        method: String,
        path: String,
        headers: Map<String, String> = emptyMap(),
        query: Map<String, String> = emptyMap(),
    ): JsonNode {
        val output = ByteArrayOutputStream()
        function.handleRequest(json.writeValueAsBytes(event(method, path, headers, query)).inputStream(), output, null)
        return json.readTree(output.toByteArray())
    }

    private fun event(
        method: String,
        path: String,
        headers: Map<String, String>,
        query: Map<String, String>,
    ) = json.createObjectNode().apply {
        put("version", "2.0")
        put("routeKey", "\$default")
        put("rawPath", path)
        put("rawQueryString", query.entries.joinToString("&") { (name, value) -> "$name=$value" })
        if (query.isNotEmpty()) {
            putObject("queryStringParameters").apply {
                query.forEach { (name, value) ->
                    put(name, value)
                }
            }
        }
        putObject("headers").apply {
            put("host", DOMAIN)
            put("user-agent", "test")
            headers.forEach { (name, value) -> put(name, value) }
        }
        putObject("requestContext").apply {
            put("accountId", "anonymous")
            put("apiId", "abc123")
            put("domainName", DOMAIN)
            put("domainPrefix", "abc123")
            putObject("http").apply {
                put("method", method)
                put("path", path)
                put("protocol", "HTTP/1.1")
                put("sourceIp", "203.0.113.10")
                put("userAgent", "test")
            }
            put("requestId", "request-1")
            put("routeKey", "\$default")
            put("stage", "\$default")
            put("time", "13/Dec/2026:10:00:00 +0000")
            put("timeEpoch", 1_797_156_000_000)
        }
        put("isBase64Encoded", false)
    }

    /** A response header, whatever the case of its name. */
    private fun header(
        response: JsonNode,
        name: String,
    ): String? =
        response
            .path("headers")
            .properties()
            .firstOrNull { it.key.equals(name, ignoreCase = true) }
            ?.value
            ?.asString()

    private companion object {
        const val DOMAIN = "abc123.lambda-url.ca-central-1.on.aws"
    }
}
