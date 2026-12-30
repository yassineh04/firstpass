package io.github.yassineh04.firstpass.eval

import io.github.yassineh04.firstpass.core.finding.Category
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDate

class EvalSummaryTest {
    @TempDir
    lateinit var dir: Path

    private val settings = EvalSettings(LocalDate.parse("2026-12-30"), "gemini", "gemini-x", "2", runs = 2)
    private val bugCase = EvalCase("kotlin-bug", "Title", "Description", "", listOf(expected(PATH, 10)))
    private val cleanCase = EvalCase("clean-change", "Title", "Description", "", emptyList())

    @Test
    fun `counts each case over its completed runs, in the order of the cases`() {
        val found = finding(PATH, 11)
        val extra = finding(PATH, 30, Category.SECURITY)
        val runs =
            listOf(
                run(bugCase, 1, CaseMatch(listOf(expected(PATH, 10) to found), emptyList(), listOf(extra))),
                run(cleanCase, 1, CaseMatch(emptyList(), emptyList(), listOf(extra))),
                run(bugCase, 2, CaseMatch(emptyList(), listOf(expected(PATH, 10)), emptyList())),
                run(cleanCase, 2, CaseMatch(emptyList(), emptyList(), emptyList())).copy(outcome = "unavailable"),
            )

        val summary = EvalSummary.of(settings, runs)

        summary.date shouldBe "2026-12-30"
        summary.provider shouldBe "gemini"
        summary.model shouldBe "gemini-x"
        summary.promptVersion shouldBe "2"
        summary.runs shouldBe 2
        summary.cases shouldContainExactly
            listOf(
                CaseCounts("kotlin-bug", clean = false, completedRuns = 2, expected = 2, matched = 1, published = 2),
                // The second run of the clean case did not complete: it measures availability, not quality.
                CaseCounts("clean-change", clean = true, completedRuns = 1, expected = 0, matched = 0, published = 1),
            )
    }

    @Test
    fun `is written as JSON next to the report and read back unchanged`() {
        val summary =
            EvalSummary(
                "2026-12-30",
                "gemini",
                "gemini-x",
                "2",
                2,
                listOf(
                    CaseCounts(
                        "clean-change",
                        clean = true,
                        completedRuns = 2,
                        expected = 0,
                        matched = 0,
                        published = 1,
                    ),
                ),
            )
        val file = SummaryFiles.besides(dir.resolve("2026-12-30-gemini-x.md"))
        Files.writeString(file, SummaryFiles.json(summary))

        file.fileName.toString() shouldBe "2026-12-30-gemini-x.json"
        SummaryFiles.read(file) shouldBe summary
        Files.readString(file) shouldContain "\"completedRuns\""
    }

    @Test
    fun `names the summary of a report without the md extension too`() {
        SummaryFiles.besides(dir.resolve("report")).fileName.toString() shouldBe "report.json"
    }

    @Test
    fun `finds the latest summary of a folder from the dates that start the file names`() {
        for (name in listOf("2026-11-08-a.json", "2026-12-30-b.json", "2026-12-02-c.json", "2026-12-31-d.md")) {
            Files.writeString(dir.resolve(name), "{}")
        }
        Files.createDirectories(dir.resolve("2027-01-01-folder.json"))

        SummaryFiles.latest(dir)?.fileName?.toString() shouldBe "2026-12-30-b.json"
    }

    @Test
    fun `finds no summary in an empty or missing folder`() {
        SummaryFiles.latest(dir).shouldBeNull()
        SummaryFiles.latest(dir.resolve("missing")).shouldBeNull()
    }

    @Test
    fun `explains a summary that is missing or cannot be read`() {
        val broken = dir.resolve("broken.json").also { Files.writeString(it, """{"date": "2026-12-30"}""") }

        shouldThrow<CliError> { SummaryFiles.read(dir.resolve("missing.json")) }.message shouldContain "not found"
        shouldThrow<CliError> { SummaryFiles.read(broken) }.message shouldContain "Cannot read"
    }

    private fun run(
        case: EvalCase,
        number: Int,
        match: CaseMatch,
    ) = CaseRun(case, number, "completed", match.matched.map { it.second } + match.extra, match)

    private companion object {
        const val PATH = "src/main/kotlin/Cart.kt"
    }
}
