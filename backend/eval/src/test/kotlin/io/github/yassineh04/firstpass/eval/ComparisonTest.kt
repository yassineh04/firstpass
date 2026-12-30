package io.github.yassineh04.firstpass.eval

import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.junit.jupiter.api.Test

class ComparisonTest {
    @Test
    fun `compares on the cases both runs have, and lists the others`() {
        val previous =
            summary(
                counts("kotlin-bug", matched = 2, published = 2),
                counts("clean-old", clean = true, published = 1),
                counts("java-removed", matched = 0, published = 5),
            )
        val current =
            summary(
                counts("clean-old", clean = true, published = 0),
                counts("kotlin-bug", matched = 1, published = 2),
                counts("ts-new", matched = 0, published = 9),
            )

        val comparison = Comparison.of("2026-11-08-gemini.json", previous, current)

        comparison.common shouldBe 2
        comparison.added shouldContainExactly listOf("ts-new")
        comparison.removed shouldContainExactly listOf("java-removed")
        comparison.before shouldBe Scores(matched = 2, published = 3, expected = 2, cleanRuns = 2, cleanFindings = 1)
        comparison.after shouldBe Scores(matched = 1, published = 2, expected = 2, cleanRuns = 2, cleanFindings = 0)
        comparison.before.precision shouldBe 2.0 / 3
        comparison.after.recall shouldBe 0.5
        comparison.after.noise shouldBe 0.0
    }

    @Test
    fun `says precision dropped only when it is lower, compared as fractions`() {
        fun dropped(
            before: Pair<Int, Int>,
            after: Pair<Int, Int>,
        ) = Comparison
            .of(
                "previous.json",
                summary(counts("case", matched = before.first, published = before.second)),
                summary(counts("case", matched = after.first, published = after.second)),
            ).precisionDropped

        dropped(before = 16 to 16, after = 15 to 16) shouldBe true
        dropped(before = 15 to 16, after = 16 to 16) shouldBe false
        dropped(before = 1 to 3, after = 2 to 6) shouldBe false
        dropped(before = 2 to 3, after = 2 to 4) shouldBe true
        // Nothing published on either side: there is no precision to compare.
        dropped(before = 0 to 0, after = 0 to 4) shouldBe false
        dropped(before = 3 to 4, after = 0 to 0) shouldBe false
    }

    @Test
    fun `leaves the ratios empty when there is nothing to divide by`() {
        val scores = Scores(matched = 0, published = 0, expected = 0, cleanRuns = 0, cleanFindings = 0)

        scores.precision.shouldBeNull()
        scores.recall.shouldBeNull()
        scores.noise.shouldBeNull()
    }

    @Test
    fun `shows the change on the common cases and says whether precision dropped`() {
        val previous =
            summary(counts("kotlin-bug", matched = 16, published = 16, expected = 16), counts("clean-a", clean = true))
        val current =
            summary(
                counts("kotlin-bug", matched = 15, published = 16, expected = 16),
                counts("clean-a", clean = true, published = 1),
                counts("ts-new"),
            )

        val section = ComparisonSection.markdown(Comparison.of("2026-11-08-gemini.json", previous, current))

        section shouldContain "## Comparison with the previous run"
        section shouldContain "2026-11-08-gemini.json"
        section shouldContain "prompt version 1"
        section shouldContain "on the cases both runs have (2)"
        section shouldContain "New cases: ts-new. Cases no longer run: none."
        // The finding on the clean case is published too: 15 matched out of 17.
        section shouldContain "| Precision | 100 % (16/16) | 88 % (15/17) | -11.8 points |"
        section shouldContain "| Recall | 100 % (16/16) | 94 % (15/16) | -6.3 points |"
        section shouldContain "| Noise | 0.0 | 0.5 | +0.5 |"
        section shouldContain "Precision dropped"
    }

    @Test
    fun `says when nothing changed, and when precision held`() {
        val same = summary(counts("kotlin-bug", matched = 1, published = 2), counts("clean-a", clean = true))

        val section = ComparisonSection.markdown(Comparison.of("previous.json", same, same))

        section shouldContain "| Precision | 50 % (1/2) | 50 % (1/2) | no change |"
        section shouldContain "| Noise | 0.0 | 0.0 | no change |"
        section shouldContain "Precision did not drop."
        section shouldNotContain "Precision dropped"
    }

    @Test
    fun `says when there is no previous run, or no case in common`() {
        ComparisonSection.markdown(null) shouldContain "No previous run to compare with."

        val section =
            ComparisonSection.markdown(
                Comparison.of("previous.json", summary(counts("old")), summary(counts("new"))),
            )

        section shouldContain "no case in common"
        section shouldNotContain "| Precision |"
    }

    private fun summary(vararg cases: CaseCounts) =
        EvalSummary("2026-11-08", "gemini", "gemini-x", "1", 2, cases.toList())

    private fun counts(
        id: String,
        clean: Boolean = false,
        matched: Int = 0,
        published: Int = 0,
        expected: Int = if (clean) 0 else 2,
    ) = CaseCounts(id, clean, completedRuns = 2, expected = expected, matched = matched, published = published)
}
