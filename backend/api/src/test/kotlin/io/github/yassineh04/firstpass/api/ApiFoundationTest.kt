package io.github.yassineh04.firstpass.api

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotBeBlank
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.web.context.WebApplicationContext
import tools.jackson.databind.json.JsonMapper

/** The whole Spring application, with requests sent in memory (MockMvc), without a real server. */
@SpringBootTest
class ApiFoundationTest {
    @Autowired
    lateinit var context: WebApplicationContext

    private lateinit var mvc: MockMvc
    private val json = JsonMapper.builder().build()

    @BeforeEach
    fun setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build()
    }

    @Test
    fun `answers the health check with the version of the build`() {
        val response = mvc.perform(get("/api/v1/health")).andReturn().response

        response.status shouldBe 200
        response.contentType shouldBe MediaType.APPLICATION_JSON_VALUE
        val body = json.readTree(response.contentAsString)
        body.path("status").asString() shouldBe "ok"
        body.path("version").asString().shouldNotBeBlank()
    }

    @Test
    fun `answers an unknown route with a Problem Details document`() {
        val response = mvc.perform(get("/api/v1/nothing-here")).andReturn().response

        response.status shouldBe 404
        response.contentType shouldBe MediaType.APPLICATION_PROBLEM_JSON_VALUE
        json.readTree(response.contentAsString).path("status").asInt() shouldBe 404
    }

    @Test
    fun `lets the dashboard call the API from its origin, and no other origin`() {
        val allowed =
            mvc
                .perform(
                    options("/api/v1/health")
                        .header(HttpHeaders.ORIGIN, "http://localhost:5173")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"),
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
        refused.status shouldBe 403
        refused.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN) shouldBe null
    }

    @Test
    fun `publishes its OpenAPI description, with the health route`() {
        val response = mvc.perform(get("/api/v1/openapi.json")).andReturn().response

        response.status shouldBe 200
        response.contentAsString shouldContain "\"/api/v1/health\""
    }
}
