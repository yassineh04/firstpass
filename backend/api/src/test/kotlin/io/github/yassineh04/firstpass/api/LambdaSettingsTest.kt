package io.github.yassineh04.firstpass.api

import io.github.yassineh04.firstpass.aws.MissingParameterException
import io.kotest.matchers.collections.shouldContainOnly
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.springframework.http.HttpHeaders
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.TestPropertySource
import org.springframework.test.context.bean.override.convention.TestBean
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import java.util.Base64

/**
 * The application with its Lambda profile, SSM Parameter Store replaced by a fake: nothing is
 * read while Spring starts (SnapStart's snapshot), then everything in one call, when first needed.
 * One scenario only, since the settings stay loaded for the whole Spring context.
 */
@ActiveProfiles(LAMBDA_PROFILE)
@TestPropertySource(properties = ["firstpass.dashboard-url=http://localhost:5173/"])
class LambdaSettingsTest : ApiTest() {
    @TestBean
    lateinit var parameterStore: ParameterStore

    private val ssm get() = parameterStore as FakeParameterStore

    @Test
    fun `reads the SSM parameters when the first sign-in needs them, then keeps them`() {
        ssm.reads shouldBe 0
        status("/api/v1/health") shouldBe 200
        status("/api/v1/me") shouldBe 401
        ssm.reads shouldBe 0

        // A parameter not created yet fails the sign-in, and a token, before any controller: both
        // answers are Problem Details the dashboard can read. The next request reads again.
        ssm.missing = true
        problem(mvc.perform(get("/api/v1/auth/login")).andReturn().response, 500, ProblemCodes.INTERNAL_ERROR)
        val failed =
            mvc
                .perform(
                    get("/api/v1/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer any-token")
                        .header(HttpHeaders.ORIGIN, "http://localhost:5173"),
                ).andReturn()
                .response
        problem(failed, 500, ProblemCodes.INTERNAL_ERROR)
        failed.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN) shouldBe "http://localhost:5173"
        ssm.missing = false
        val token = signIn()

        status("/api/v1/me", token) shouldBe 200
        ssm.reads shouldBe 3
        github.redirects shouldContainOnly listOf("https://abc123.lambda-url.ca-central-1.on.aws/api/v1/auth/callback")
    }

    private fun status(
        path: String,
        token: String? = null,
    ): Int {
        val request = get(path).apply { if (token != null) header(HttpHeaders.AUTHORIZATION, "Bearer $token") }
        val response = mvc.perform(request).andReturn().response
        return response.status
    }

    companion object {
        @JvmStatic
        fun parameterStore(): ParameterStore =
            FakeParameterStore(
                mapOf(
                    "/firstpass/github/client-id" to "Iv1.test-client",
                    "/firstpass/github/client-secret" to "test-client-secret",
                    "/firstpass/auth/jwt-signing-key" to Base64.getEncoder().encodeToString(signingKey),
                    "/firstpass/api/url" to "https://abc123.lambda-url.ca-central-1.on.aws/",
                ),
            )
    }
}

/** A Parameter Store holding [values]; with [missing], it fails as SsmSettings does for a missing parameter. */
class FakeParameterStore(
    private val values: Map<String, String>,
) : ParameterStore {
    @Volatile
    var reads = 0

    @Volatile
    var missing = false

    override fun load(parameters: Map<String, String>): Map<String, String> {
        reads++
        if (missing) throw MissingParameterException(listOf("/firstpass/api/url"))
        return parameters.mapNotNull { (name, setting) -> values[name]?.let { setting to it } }.toMap()
    }
}
