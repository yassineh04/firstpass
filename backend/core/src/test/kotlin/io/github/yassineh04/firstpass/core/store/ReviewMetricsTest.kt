package io.github.yassineh04.firstpass.core.store

import io.github.yassineh04.firstpass.core.finding.Category
import io.github.yassineh04.firstpass.core.finding.Finding
import io.github.yassineh04.firstpass.core.finding.Severity
import io.github.yassineh04.firstpass.core.webhook.ReviewTrigger
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.time.Instant

class ReviewMetricsTest {
    @Test
    fun `counts a published review with its duration and its findings by severity and category`() {
        val findings =
            listOf(
                record(0, Severity.MAJOR, Category.BUG, inline = true),
                record(1, Severity.MAJOR, Category.SECURITY, inline = true),
                record(2, Severity.NIT, Category.BUG, inline = false),
            )

        ReviewMetrics.of(run(RunStatus.PUBLISHED, posted = 2, summarized = 1), findings) shouldBe
            ReviewMetrics(
                durationMs = 4_200,
                findingsPosted = 2,
                findingsSummarized = 1,
                bySeverity = mapOf(Severity.MAJOR to 2, Severity.NIT to 1),
                byCategory = mapOf(Category.BUG to 2, Category.SECURITY to 1),
            )
    }

    @Test
    fun `counts a review that found nothing new, without findings`() {
        ReviewMetrics.of(run(RunStatus.NOTHING_NEW), emptyList()) shouldBe
            ReviewMetrics(4_200, findingsPosted = 0, findingsSummarized = 0, emptyMap(), emptyMap())
    }

    @Test
    fun `does not count a run whose head was not reviewed`() {
        val notReviewed =
            listOf(RunStatus.PUBLISH_REJECTED, RunStatus.UNAVAILABLE, RunStatus.QUOTA_REACHED, RunStatus.OUTDATED)

        notReviewed.forEach { ReviewMetrics.of(run(it), emptyList()).shouldBeNull() }
    }

    private fun run(
        status: RunStatus,
        posted: Int = 0,
        summarized: Int = 0,
    ) = ReviewRunRecord(
        runId = "delivery-1",
        repoId = 7,
        pullRequest = 3,
        headSha = "head1",
        trigger = ReviewTrigger.OPENED,
        status = status,
        receivedAt = Instant.parse("2026-12-22T10:00:00Z"),
        startedAt = Instant.parse("2026-12-22T10:00:01Z"),
        durationMs = 4_200,
        usage = emptyList(),
        filesReviewed = 2,
        filesSkipped = 0,
        findingsPosted = posted,
        findingsSummarized = summarized,
    )

    private fun record(
        index: Int,
        severity: Severity,
        category: Category,
        inline: Boolean,
    ) = FindingRecord(
        runId = "delivery-1",
        index = index,
        finding = Finding("src/App.kt", null, 10 + index, severity, category, "Title", "Body.", null, 0.9, "fp$index"),
        inline = inline,
    )
}
