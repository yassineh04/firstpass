package io.github.yassineh04.firstpass.persistence

import io.github.yassineh04.firstpass.core.finding.Category
import io.github.yassineh04.firstpass.core.finding.Feedback
import io.github.yassineh04.firstpass.core.finding.Finding
import io.github.yassineh04.firstpass.core.finding.Severity
import io.github.yassineh04.firstpass.core.store.CommentedFinding
import io.github.yassineh04.firstpass.core.store.FindingRecord
import io.github.yassineh04.firstpass.core.store.ReviewRunRecord
import io.github.yassineh04.firstpass.core.store.RunStatus
import io.github.yassineh04.firstpass.core.webhook.ReviewTrigger
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class DynamoFeedbackStoreTest {
    private val table = DynamoLocal.freshTable()
    private val clock = Clock.fixed(T0.plus(Duration.ofDays(1)), ZoneOffset.UTC)
    private val runs = DynamoReviewRunStore(table, clock)
    private val store = DynamoFeedbackStore(table, clock)

    /** A review of [pullRequest] started at [startedAt], whose findings have the comments [commentIds] (null: none). */
    private fun save(
        runId: String,
        startedAt: Instant,
        commentIds: List<Long?>,
        pullRequest: Int = 3,
        feedback: Feedback = Feedback.NONE,
    ) {
        val run =
            ReviewRunRecord(
                runId,
                7,
                pullRequest,
                "head1",
                ReviewTrigger.OPENED,
                RunStatus.PUBLISHED,
                startedAt.minusMillis(500),
                startedAt,
                2_000,
                emptyList(),
                1,
                0,
                commentIds.count { it != null },
                commentIds.count { it == null },
            )
        val findings =
            commentIds.mapIndexed { index, id ->
                val finding =
                    Finding("src/A.kt", null, index + 1, Severity.MINOR, Category.BUG, "T", "B", null, 0.8, "f$index")
                FindingRecord(runId, index, finding, inline = id != null, commentId = id, feedback = feedback)
            }
        runs.save(run, findings)
    }

    @Test
    fun `finds the commented findings of every review of a pull request, with the day each review started`() {
        save("first", Instant.parse("2026-11-09T23:59:59Z"), listOf(900, null))
        // Received half a second earlier, on the day before.
        save("second", Instant.parse("2026-11-10T00:00:00.200Z"), listOf(910), feedback = Feedback.REJECTED)
        save("other", Instant.parse("2026-11-09T12:00:00Z"), listOf(920), pullRequest = 4)

        store.commentedFindings(7, 3) shouldContainExactlyInAnyOrder
            listOf(
                CommentedFinding("first", 0, 900, LocalDate.parse("2026-11-09"), Feedback.NONE),
                CommentedFinding("second", 0, 910, LocalDate.parse("2026-11-10"), Feedback.REJECTED),
            )
        store.commentedFindings(7, 5).shouldBeEmpty()
    }

    @Test
    fun `records a feedback only over the one it read, and never creates a finding`() {
        save("first", T0, listOf(900))

        store.recordFeedback("first", 0, Feedback.NONE, Feedback.ACCEPTED) shouldBe true
        store.recordFeedback("first", 0, Feedback.NONE, Feedback.REJECTED) shouldBe false
        store.recordFeedback("unknown", 0, Feedback.NONE, Feedback.ACCEPTED) shouldBe false

        table.items("RUN#first", "FINDING#").single().string("feedback") shouldBe "accepted"
        table.items("RUN#unknown").shouldBeEmpty()
    }

    @Test
    fun `skips the reviews past their expiry, before DynamoDB's TTL deletes them`() {
        save("first", T0, listOf(900))
        val later = Clock.fixed(T0.plus(Duration.ofDays(181)), ZoneOffset.UTC)

        DynamoFeedbackStore(table, later).commentedFindings(7, 3).shouldBeEmpty()
    }
}
