package io.github.yassineh04.firstpass.api

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import org.junit.jupiter.api.Test
import org.springframework.http.MediaType
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import tools.jackson.databind.json.JsonMapper

class FailureProblemFilterTest {
    private val json = JsonMapper.builder().build()
    private val filter = FailureProblemFilter(ProblemResponses(json))
    private val request = MockHttpServletRequest("GET", "/api/v1/me")

    @Test
    fun `answers a failure with a 500 Problem Details, without its detail or what was written before it`() {
        val response = MockHttpServletResponse()
        response.setHeader("Access-Control-Allow-Origin", "http://localhost:5173")

        filter.doFilter(request, response) { _, started ->
            started.outputStream.write("partial".toByteArray())
            error("DynamoDB did not answer")
        }

        response.status shouldBe 500
        response.contentType shouldBe MediaType.APPLICATION_PROBLEM_JSON_VALUE
        response.getHeader("Access-Control-Allow-Origin") shouldBe "http://localhost:5173"
        response.contentAsString.let {
            it shouldNotContain "partial"
            it shouldNotContain "DynamoDB"
        }
        json.readTree(response.contentAsString).path("code").asString() shouldBe ProblemCodes.INTERNAL_ERROR
    }

    @Test
    fun `lets the failure itself through once the answer has been sent`() {
        val response = MockHttpServletResponse()

        shouldThrow<IllegalStateException> {
            filter.doFilter(request, response) { _, started ->
                started.flushBuffer()
                error("Too late for a Problem Details")
            }
        }.message shouldBe "Too late for a Problem Details"
    }
}
