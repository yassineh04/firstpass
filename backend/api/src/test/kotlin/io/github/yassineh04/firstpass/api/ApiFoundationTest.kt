package io.github.yassineh04.firstpass.api

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotBeBlank
import io.kotest.matchers.string.shouldNotContain
import org.junit.jupiter.api.Test
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options

class ApiFoundationTest : ApiTest() {
    @Test
    fun `answers the health check with the version of the build, without a token`() {
        val response = mvc.perform(get("/api/v1/health")).andReturn().response

        response.status shouldBe 200
        response.contentType shouldBe MediaType.APPLICATION_JSON_VALUE
        val body = json.readTree(response.contentAsString)
        body.path("status").asString() shouldBe "ok"
        body.path("version").asString().shouldNotBeBlank()
    }

    @Test
    fun `answers an unknown route with a Problem Details document, after checking the token`() {
        val anonymous = mvc.perform(get("/api/v1/nothing-here")).andReturn().response
        val signedIn =
            mvc
                .perform(get("/api/v1/nothing-here").header(HttpHeaders.AUTHORIZATION, "Bearer ${signIn()}"))
                .andReturn()
                .response

        anonymous.status shouldBe 401
        signedIn.status shouldBe 404
        signedIn.contentType shouldBe MediaType.APPLICATION_PROBLEM_JSON_VALUE
        json.readTree(signedIn.contentAsString).let {
            it.path("status").asInt() shouldBe 404
            it.path("code").asString() shouldBe "not_found"
        }
    }

    @Test
    fun `lets the dashboard call the API from its origin, and no other origin`() {
        val allowed =
            mvc
                .perform(
                    options("/api/v1/health")
                        .header(HttpHeaders.ORIGIN, "http://localhost:5173")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "authorization"),
                ).andReturn()
                .response
        val refused =
            mvc
                .perform(
                    options("/api/v1/health")
                        .header(HttpHeaders.ORIGIN, "https://attacker.example")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"),
                ).andReturn()
                .response

        allowed.status shouldBe 200
        allowed.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN) shouldBe "http://localhost:5173"
        allowed.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_HEADERS) shouldBe "authorization"
        allowed.getHeader(HttpHeaders.ACCESS_CONTROL_MAX_AGE) shouldBe "3600"
        refused.status shouldBe 403
        refused.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN) shouldBe null
    }

    @Test
    fun `lets the dashboard read the answers of Spring Security too, such as an expired session`() {
        val response =
            mvc
                .perform(get("/api/v1/me").header(HttpHeaders.ORIGIN, "http://localhost:5173"))
                .andReturn()
                .response

        response.status shouldBe 401
        response.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN) shouldBe "http://localhost:5173"
    }

    @Test
    fun `publishes its OpenAPI description, without exposing the session as a parameter`() {
        val response = mvc.perform(get("/api/v1/openapi.json")).andReturn().response

        response.status shouldBe 200
        response.contentAsString shouldContain "\"/api/v1/health\""
        response.contentAsString shouldContain "\"/api/v1/me\""
        response.contentAsString shouldContain "\"/api/v1/installations/{installationId}/repos\""
        response.contentAsString shouldContain "\"/api/v1/repos/{repoId}\""
        response.contentAsString shouldContain "\"/api/v1/repos/{repoId}/settings\""
        response.contentAsString shouldContain "\"/api/v1/repos/{repoId}/reviews\""
        response.contentAsString shouldContain "\"/api/v1/reviews/{runId}\""
        response.contentAsString shouldNotContain "\"name\":\"session\""
    }
}
