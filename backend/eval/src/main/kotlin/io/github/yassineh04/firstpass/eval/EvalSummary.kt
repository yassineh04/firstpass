package io.github.yassineh04.firstpass.eval

import tools.jackson.core.JacksonException
import java.nio.file.Files
import java.nio.file.Path

/**
 * The counts of one case over the runs of an evaluation: what a later evaluation needs to compare
 * with it. Like the metrics, they leave out the runs whose review did not complete.
 */
internal data class CaseCounts(
    val id: String,
    val clean: Boolean,
    val completedRuns: Int,
    val expected: Int,
    val matched: Int,
    val published: Int,
)

/**
 * What an evaluation measured, written as JSON next to its Markdown report, so that the next
 * evaluation can compare with it without parsing the report.
 */
internal data class EvalSummary(
    val date: String,
    val provider: String,
    val model: String,
    val promptVersion: String,
    val runs: Int,
    val cases: List<CaseCounts>,
) {
    companion object {
        fun of(
            settings: EvalSettings,
            runs: List<CaseRun>,
        ): EvalSummary =
            EvalSummary(
                date = settings.date.toString(),
                provider = settings.provider,
                model = settings.model,
                promptVersion = settings.promptVersion,
                runs = settings.runs,
                cases = runs.groupBy { it.case.id }.map { (id, caseRuns) -> counts(id, caseRuns) },
            )

        private fun counts(
            id: String,
            caseRuns: List<CaseRun>,
        ): CaseCounts {
            val completed = caseRuns.filter { it.outcome == Outcomes.COMPLETED }
            return CaseCounts(
                id = id,
                clean = caseRuns.first().case.clean,
                completedRuns = completed.size,
                expected = completed.sumOf { it.case.expected.size },
                matched = completed.sumOf { it.match.matched.size },
                published = completed.sumOf { it.findings.size },
            )
        }
    }
}

/** The summaries kept next to the reports, in `eval/results/`. */
internal object SummaryFiles {
    private const val REPORT_EXTENSION = ".md"
    private const val EXTENSION = ".json"

    /** Where the summary of [report] goes: the same name, with .json instead of .md. */
    fun besides(report: Path): Path =
        report.resolveSibling(report.fileName.toString().removeSuffix(REPORT_EXTENSION) + EXTENSION)

    /**
     * The summary of the latest evaluation in [folder], or null when there is none. File names
     * start with the date of the run, so the latest is the last one in name order.
     */
    fun latest(folder: Path): Path? {
        if (!Files.isDirectory(folder)) return null
        return Files
            .list(folder)
            .use { entries ->
                entries.filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(EXTENSION) }.toList()
            }.maxByOrNull { it.fileName.toString() }
    }

    fun read(file: Path): EvalSummary {
        if (!Files.isRegularFile(file)) throw CliError("Previous run not found: ${file.toAbsolutePath()}")
        return try {
            JSON.readValue(TextFiles.read(file), EvalSummary::class.java)
        } catch (error: JacksonException) {
            throw CliError("Cannot read the previous run ${file.toAbsolutePath()}: ${error.originalMessage}", error)
        }
    }

    fun json(summary: EvalSummary): String = JSON.writerWithDefaultPrettyPrinter().writeValueAsString(summary) + "\n"
}
