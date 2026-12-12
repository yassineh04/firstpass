package io.github.yassineh04.firstpass.core.store

import io.github.yassineh04.firstpass.core.settings.ConfigIssue
import io.github.yassineh04.firstpass.core.settings.ConfigProblem
import io.github.yassineh04.firstpass.core.settings.Expectation
import io.github.yassineh04.firstpass.core.settings.ParsedConfig
import io.github.yassineh04.firstpass.core.settings.SettingsOverrides
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.time.Instant

class FileSettingsSnapshotTest {
    private val readAt = Instant.parse("2026-12-11T10:00:00.123456Z")

    @Test
    fun `keeps the instructions as the model receives them, without secrets and cut to its limit`() {
        val token = listOf("gh", "p_", "a1B2".repeat(9)).joinToString("")
        val config = ParsedConfig(SettingsOverrides(instructions = "Use $token\n" + "x".repeat(1200)), emptyList())

        val snapshot = FileSettingsSnapshot.of("main", readAt, config)

        val instructions = snapshot.overrides?.instructions.orEmpty()
        instructions.length shouldBe 1000
        instructions.startsWith("Use [REDACTED:") shouldBe true
        instructions.contains(token) shouldBe false
        snapshot.readAt shouldBe Instant.parse("2026-12-11T10:00:00.123Z")
    }

    @Test
    fun `keeps at most 50 problems, without the value or the parser message, and with short names`() {
        val issues =
            listOf(ConfigIssue(null, ConfigProblem.INVALID_FILE, detail = "line 2: secret: abc")) +
                (1..60).map { ConfigIssue("k".repeat(150) + it, ConfigProblem.INVALID_VALUE, Expectation.Text) }

        val snapshot = FileSettingsSnapshot.of("main", readAt, ParsedConfig(SettingsOverrides(), issues))

        snapshot.issues shouldHaveSize 50
        snapshot.issues.first() shouldBe FileIssue(null, ConfigProblem.INVALID_FILE)
        snapshot.issues[1] shouldBe FileIssue("k".repeat(100), ConfigProblem.INVALID_VALUE)
        snapshot.found shouldBe true
    }

    @Test
    fun `remembers that the base branch has no file`() {
        val snapshot = FileSettingsSnapshot.of("main", readAt, config = null)

        snapshot shouldBe FileSettingsSnapshot("main", Instant.parse("2026-12-11T10:00:00.123Z"), null, emptyList())
        snapshot.found shouldBe false
    }
}
