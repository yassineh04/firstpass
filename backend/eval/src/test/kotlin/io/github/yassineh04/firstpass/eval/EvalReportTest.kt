package io.github.yassineh04.firstpass.eval

import io.github.yassineh04.firstpass.core.finding.Category
import io.github.yassineh04.firstpass.core.quota.QuotaReason
import io.github.yassineh04.firstpass.core.review.LlmFailure
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.ints.shouldBeLessThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.Test
import java.time.LocalDate

class EvalReportTest {
    private val settings = EvalSettings(LocalDate.parse("2026-11-07"), "groq", "openai/gpt-oss-120b", "1", runs = 2)

    @Test
    fun `names the report after the date and a file-safe model name`() {
        EvalReport.fileName(settings) shouldBe "2026-11-07-openai-gpt-oss-120b.md"
    }

    @Test
    fun `formats ratios the same way in every locale`() {
        Numbers.percent(0.756) shouldBe "76 %"
        Numbers.percent(null) shouldBe "n/a"
        Numbers.decimal(0.5) shouldBe "0.5"
        Numbers.decimal(null) shouldBe "n/a"
    }

    @Test
    fun `reports the metrics against their targets, per category, per case, and the token estimate`() {
        val bug = EvalCase("kotlin-bug", "Title", "Description", "", listOf(expected(PATH, 10)))
        val clean = EvalCase("clean-change", "Title", "Description", "", emptyList())
        val found = finding(PATH, 11)
        val extra = finding(PATH, 30, Category.SECURITY)
        val runs =
            listOf(
                CaseRun(
                    bug,
                    1,
                    "completed",
                    listOf(found, extra),
                    CaseMatch(listOf(expected(PATH, 10) to found), emptyList(), listOf(extra)),
                ),
                CaseRun(
                    clean,
                    1,
                    "unavailable",
                    emptyList(),
                    CaseMatch(emptyList(), emptyList(), emptyList()),
                    failures = listOf(BatchFailure("groq", LlmFailure.UNAVAILABLE)),
                ),
            )
        val calls =
            listOf(CallRecord("groq", 1000, 1100), CallRecord("groq", 1000, 1300), CallRecord("groq", 1000, null))

        val report = EvalReport.markdown(settings, runs, calls)

        report shouldContain "# Evaluation of 2026-11-07"
        report shouldContain "groq"
        report shouldContain "openai/gpt-oss-120b"
        report shouldContain "| Precision | 50 % (1/2) | 70 % or more |"
        report shouldContain "| Recall | 100 % (1/1) | 60 % or more |"
        // The clean case was not reviewed, so there is nothing to measure noise on.
        report shouldContain "| Noise | n/a | 1 or less |"
        report shouldContain "| bug | 1 | 1 | 1 | 0 |"
        report shouldContain "| security | 0 | 0 | 1 | 1 |"
        report shouldContain "| kotlin-bug | 1 | 1 | 1 | completed |"
        report shouldContain "| clean-change | 0 | 0 | 0 | unavailable (1 failed batch) |"
        report shouldContain "| 2 | 2000 | 2400 | 1.20 |"
    }

    @Test
    fun `lists the failures with their provider and reason, and the missed problems of completed reviews only`() {
        val bug = EvalCase("kotlin-bug", "Title", "Description", "", listOf(expected(PATH, 10)))
        val clean = EvalCase("clean-change", "Title", "Description", "", emptyList())
        val missed = CaseMatch(emptyList(), listOf(expected(PATH, 10)), emptyList())
        val nothing = CaseMatch(emptyList(), emptyList(), emptyList())
        val rateLimited = BatchFailure("gemini", LlmFailure.RATE_LIMITED)
        val runs =
            listOf(
                CaseRun(bug, 1, "completed", emptyList(), missed),
                CaseRun(bug, 2, "unavailable", emptyList(), missed, failures = listOf(rateLimited, rateLimited)),
                CaseRun(
                    bug,
                    3,
                    "completed",
                    emptyList(),
                    missed,
                    failures = listOf(BatchFailure("groq", LlmFailure.INVALID_OUTPUT)),
                ),
                CaseRun(clean, 1, "quota_exceeded", emptyList(), nothing, quotaReason = QuotaReason.PROVIDER_TOKENS),
            )

        val report = EvalReport.markdown(settings, runs, emptyList())

        report shouldContain
            "## Failures\n\n" +
            "Reviews that did not complete are left out of the metrics. " +
            "In a completed review, the problems of a failed batch count as missed.\n\n" +
            "- kotlin-bug, run 2, unavailable: gemini RATE_LIMITED (2 batches)\n" +
            "- kotlin-bug, run 3, completed: groq INVALID_OUTPUT\n" +
            "- clean-change, run 1, quota_exceeded: PROVIDER_TOKENS\n"
        report shouldContain
            "## Missed problems\n\n" +
            "Reviews that completed only, like the metrics.\n\n" +
            "- kotlin-bug, run 1: $PATH:10 (bug)\n" +
            "- kotlin-bug, run 3: $PATH:10 (bug)\n\n"
        report.indexOf("## Failures") shouldBeGreaterThan report.indexOf("## Per case")
        report.indexOf("## Failures") shouldBeLessThan report.indexOf("## Missed problems")
    }

    @Test
    fun `says when no review had a failure`() {
        EvalReport.markdown(settings, emptyList(), emptyList()) shouldContain
            "count as missed.\n\nNone."
    }

    @Test
    fun `puts the comparison with the previous run between the metrics and the cases`() {
        val report = EvalReport.markdown(settings, emptyList(), emptyList(), comparison = null)

        report shouldContain "## Comparison with the previous run\n\nNo previous run to compare with."
        report.indexOf("## Comparison") shouldBeGreaterThan report.indexOf("## Per category")
        report.indexOf("## Comparison") shouldBeLessThan report.indexOf("## Per case")
    }

    @Test
    fun `says when no model was called`() {
        EvalReport.markdown(settings, emptyList(), emptyList()) shouldContain "No model call"
    }

    private companion object {
        const val PATH = "src/main/kotlin/Cart.kt"
    }
}
