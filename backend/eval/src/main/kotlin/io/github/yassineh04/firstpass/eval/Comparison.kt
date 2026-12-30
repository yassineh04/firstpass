package io.github.yassineh04.firstpass.eval

import io.github.yassineh04.firstpass.eval.Numbers.decimal
import io.github.yassineh04.firstpass.eval.Numbers.decimalChange
import io.github.yassineh04.firstpass.eval.Numbers.fraction
import io.github.yassineh04.firstpass.eval.Numbers.pointChange

/** Precision, recall and noise of some cases, from their counts. A ratio without any denominator is null. */
internal data class Scores(
    val matched: Int,
    val published: Int,
    val expected: Int,
    val cleanRuns: Int,
    val cleanFindings: Int,
) {
    val precision: Double? get() = Numbers.ratio(matched, published)
    val recall: Double? get() = Numbers.ratio(matched, expected)
    val noise: Double? get() = Numbers.ratio(cleanFindings, cleanRuns)

    /**
     * True when this precision is lower than [other]'s, compared as fractions, without rounding. A
     * side without any published finding has no precision: both products are then 0, never lower.
     */
    fun precisionBelow(other: Scores): Boolean = matched.toLong() * other.published < other.matched.toLong() * published

    companion object {
        fun of(cases: List<CaseCounts>): Scores {
            val clean = cases.filter { it.clean }
            return Scores(
                matched = cases.sumOf { it.matched },
                published = cases.sumOf { it.published },
                expected = cases.sumOf { it.expected },
                cleanRuns = clean.sumOf { it.completedRuns },
                cleanFindings = clean.sumOf { it.published },
            )
        }
    }
}

/**
 * An evaluation next to a previous one, [baseline], on the [common] cases both have: a case added
 * or removed changes the numbers without any change in the quality of the review.
 */
internal data class Comparison(
    val baseline: String,
    val previous: EvalSummary,
    val common: Int,
    val added: List<String>,
    val removed: List<String>,
    val before: Scores,
    val after: Scores,
) {
    /** Precision on the common cases is lower than before: the change under test should not be merged. */
    val precisionDropped: Boolean get() = after.precisionBelow(before)

    companion object {
        fun of(
            baseline: String,
            previous: EvalSummary,
            current: EvalSummary,
        ): Comparison {
            val previousIds = previous.cases.map { it.id }
            val currentIds = current.cases.map { it.id }
            val common = previousIds.toSet() intersect currentIds.toSet()
            return Comparison(
                baseline = baseline,
                previous = previous,
                common = common.size,
                added = currentIds.filter { it !in common },
                removed = previousIds.filter { it !in common },
                before = Scores.of(previous.cases.filter { it.id in common }),
                after = Scores.of(current.cases.filter { it.id in common }),
            )
        }
    }
}

/** The report section that compares with the previous run. */
internal object ComparisonSection {
    private const val TITLE = "## Comparison with the previous run"
    private const val NOTHING_IN_COMMON = "The two runs have no case in common, so there is nothing to compare."

    fun markdown(comparison: Comparison?): String =
        when {
            comparison == null -> "$TITLE\n\nNo previous run to compare with."
            comparison.common == 0 -> "$TITLE\n\n${intro(comparison)}\n$NOTHING_IN_COMMON"
            else -> "$TITLE\n\n${intro(comparison)}\n${table(comparison)}"
        }

    private fun intro(comparison: Comparison): String {
        val previous = comparison.previous
        return "Previous run: ${comparison.baseline}, provider ${previous.provider}, model ${previous.model}, " +
            "prompt version ${previous.promptVersion}, ${previous.runs} run(s) each."
    }

    private fun table(comparison: Comparison): String {
        val before = comparison.before
        val after = comparison.after
        return listOf(
            "Compared on the cases both runs have (${comparison.common}): " +
                "a case added or removed changes the numbers, not the quality of the review.",
            "New cases: ${names(comparison.added)}. Cases no longer run: ${names(comparison.removed)}.",
            "",
            "| Metric | Previous | This run | Change |",
            "| --- | --- | --- | --- |",
            "| Precision | ${fraction(before.precision, before.matched, before.published)} | " +
                "${fraction(after.precision, after.matched, after.published)} | " +
                "${pointChange(before.precision, after.precision)} |",
            "| Recall | ${fraction(before.recall, before.matched, before.expected)} | " +
                "${fraction(after.recall, after.matched, after.expected)} | " +
                "${pointChange(before.recall, after.recall)} |",
            "| Noise | ${decimal(before.noise)} | ${decimal(after.noise)} | " +
                "${decimalChange(before.noise, after.noise)} |",
            "",
            if (comparison.precisionDropped) {
                "Precision dropped: the change under test should not be merged as it is."
            } else {
                "Precision did not drop."
            },
        ).joinToString("\n")
    }

    private fun names(ids: List<String>): String = ids.joinToString(", ").ifEmpty { "none" }
}
