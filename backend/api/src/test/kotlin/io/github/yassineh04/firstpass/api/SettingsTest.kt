package io.github.yassineh04.firstpass.api

import io.github.yassineh04.firstpass.api.auth.SessionKey
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.util.Base64

class SettingsTest {
    @Test
    fun `reads the dot env file with the rules of local-dev`() {
        DotEnv.parse(
            listOf(
                "\uFEFF# Local configuration",
                "",
                "GITHUB_CLIENT_ID=Iv1.abc",
                "export DYNAMODB_TABLE = firstpass ",
                "QUOTED=\"two words\"",
                "EMPTY=",
                "not a setting",
                "=no key",
            ),
        ) shouldBe
            mapOf(
                "GITHUB_CLIENT_ID" to "Iv1.abc",
                "DYNAMODB_TABLE" to "firstpass",
                "QUOTED" to "two words",
                "EMPTY" to "",
            )
    }

    @Test
    fun `reads nothing when there is no dot env file`(
        @TempDir folder: Path,
    ) {
        DotEnv.read(folder.resolve(".env")) shouldBe emptyMap()
        Files.writeString(folder.resolve(".env"), "DYNAMODB_TABLE=other\n")
        DotEnv.read(folder.resolve(".env")) shouldBe mapOf("DYNAMODB_TABLE" to "other")
    }

    @Test
    fun `accepts a signing key of 32 random bytes or more, and explains any other value without printing it`() {
        val good = Base64.getEncoder().encodeToString(ByteArray(32) { it.toByte() })
        SessionKey.decode(good).encoded.size shouldBe 32

        shouldThrow<IllegalArgumentException> { SessionKey.decode(" ") }.message shouldContain "missing"
        shouldThrow<IllegalArgumentException> { SessionKey.decode("not base64!") }.message shouldContain "Base64"
        val short = Base64.getEncoder().encodeToString(ByteArray(16))
        shouldThrow<IllegalArgumentException> { SessionKey.decode(short) }.message.let {
            it shouldContain "32"
            it shouldNotContain short
        }
    }
}
