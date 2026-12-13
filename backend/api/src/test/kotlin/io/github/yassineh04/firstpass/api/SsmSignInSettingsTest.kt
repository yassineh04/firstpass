package io.github.yassineh04.firstpass.api

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.junit.jupiter.api.Test
import java.util.Base64

class SsmSignInSettingsTest {
    private val key = Base64.getEncoder().encodeToString(ByteArray(32) { it.toByte() })
    private val values =
        mutableMapOf(
            "/fp/github/client-id" to "Iv1.client",
            "/fp/github/client-secret" to "client-secret-value",
            "/fp/auth/jwt-signing-key" to key,
            "/fp/api/url" to "https://abc123.lambda-url.ca-central-1.on.aws/",
        )
    private val requested = mutableListOf<Set<String>>()
    private val parameters =
        ParameterStore { names ->
            requested += names.keys
            names.mapNotNull { (name, setting) -> values[name]?.let { setting to it } }.toMap()
        }

    @Test
    fun `reads the four parameters under the prefix in one call, and derives the callback from the API URL`() {
        val settings = SsmSignInSettings(parameters, "/fp").load()

        requested.single() shouldContainExactlyInAnyOrder
            listOf("/fp/github/client-id", "/fp/github/client-secret", "/fp/auth/jwt-signing-key", "/fp/api/url")
        settings.clientId shouldBe "Iv1.client"
        settings.clientSecret shouldBe "client-secret-value"
        settings.redirectUri shouldBe "https://abc123.lambda-url.ca-central-1.on.aws/api/v1/auth/callback"
        settings.signingKey.encoded.size shouldBe 32
        settings.toString().let {
            it shouldNotContain "client-secret-value"
            it shouldNotContain key
        }
    }

    @Test
    fun `accepts the API URL without its final slash`() {
        values["/fp/api/url"] = " https://api.example "

        SsmSignInSettings(parameters, "/fp").load().redirectUri shouldBe "https://api.example/api/v1/auth/callback"
    }

    @Test
    fun `refuses an API URL that is not https, and a key that is too short, naming the parameter only`() {
        values["/fp/api/url"] = "http://abc123.lambda-url.ca-central-1.on.aws/"
        shouldThrow<IllegalArgumentException> { SsmSignInSettings(parameters, "/fp").load() }.message shouldContain
            "/fp/api/url"

        values["/fp/api/url"] = "https://abc123.lambda-url.ca-central-1.on.aws/"
        val short = Base64.getEncoder().encodeToString(ByteArray(16) { 7 })
        values["/fp/auth/jwt-signing-key"] = short
        shouldThrow<IllegalArgumentException> { SsmSignInSettings(parameters, "/fp").load() }.message.let {
            it shouldContain "/fp/auth/jwt-signing-key"
            it shouldNotContain short
        }
    }
}
