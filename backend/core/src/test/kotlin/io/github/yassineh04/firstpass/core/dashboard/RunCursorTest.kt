package io.github.yassineh04.firstpass.core.dashboard

import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldMatch
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.Base64

class RunCursorTest {
    private val cursor = RunCursor(Instant.parse("2026-12-11T10:00:00.123Z"), "72d3162e-cc78-11e3-81ab-4c9367dc0958")

    @Test
    fun `reads back the cursor it wrote, as text safe in a query string`() {
        val text = cursor.encode()

        text shouldMatch Regex("[A-Za-z0-9_-]+")
        RunCursor.decode(text) shouldBe cursor
    }

    @Test
    fun `refuses any text it did not write`() {
        fun encoded(raw: String) = Base64.getUrlEncoder().withoutPadding().encodeToString(raw.toByteArray())

        listOf(
            "",
            "not base64!",
            encoded("1765447200123"),
            encoded("soon:run-1"),
            encoded("-1:run-1"),
            encoded("1765447200123:"),
            encoded("1765447200123:run#1"),
            encoded("1765447200123:" + "r".repeat(65)),
            encoded("253402300800000:run-1"),
            "A".repeat(201),
        ).forEach { RunCursor.decode(it).shouldBeNull() }
    }

    @Test
    fun `accepts the run ids of GitHub deliveries and nothing else`() {
        RunCursor.isRunId("72d3162e-cc78-11e3-81ab-4c9367dc0958") shouldBe true
        RunCursor.isRunId("run_a-1") shouldBe true
        RunCursor.isRunId("") shouldBe false
        RunCursor.isRunId("run/1") shouldBe false
        RunCursor.isRunId("r".repeat(65)) shouldBe false
    }
}
