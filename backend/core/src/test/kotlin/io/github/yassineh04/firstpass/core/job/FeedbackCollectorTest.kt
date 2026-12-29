package io.github.yassineh04.firstpass.core.job

import io.github.yassineh04.firstpass.core.finding.CommentSignals
import io.github.yassineh04.firstpass.core.finding.Feedback
import io.github.yassineh04.firstpass.core.github.CommentFeedbackPort
import io.github.yassineh04.firstpass.core.publish.finding
import io.github.yassineh04.firstpass.core.store.FeedbackStore
import io.github.yassineh04.firstpass.core.store.FindingRecord
import io.github.yassineh04.firstpass.core.store.ReviewRunRecord
import io.github.yassineh04.firstpass.core.store.RunStatus
import io.github.yassineh04.firstpass.core.webhook.Job
import io.github.yassineh04.firstpass.core.webhook.ReviewTrigger
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.maps.shouldContainExactly
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.time.Instant

class FeedbackCollectorTest {
    private val stores = MemoryStores()
    private val signals = mutableMapOf<Long, CommentSignals>()
    private val asked = mutableListOf<Int>()
    private val github =
        CommentFeedbackPort { _, _, number ->
            asked += number
            signals.toMap()
        }
    private val closing = Job.PullRequestClosed("delivery-5", RECEIVED_AT, 42, SANDBOX, pullRequest = 3, merged = true)

    private fun collector(store: FeedbackStore = stores) = FeedbackCollector(stores, store, github, stores)

    /** A published review of [pullRequest] whose findings became the comments [commentIds], or unlinked (null). */
    private fun review(
        runId: String,
        startedAt: Instant,
        commentIds: List<Long?>,
        pullRequest: Int = 3,
    ) {
        val run =
            ReviewRunRecord(
                runId,
                repoId = 7,
                pullRequest = pullRequest,
                headSha = "head1",
                trigger = ReviewTrigger.OPENED,
                status = RunStatus.PUBLISHED,
                receivedAt = startedAt,
                startedAt = startedAt,
                durationMs = 1_000,
                usage = emptyList(),
                filesReviewed = 1,
                filesSkipped = 0,
                findingsPosted = commentIds.size,
                findingsSummarized = 0,
            )
        val findings =
            commentIds.mapIndexed { index, id ->
                FindingRecord(runId, index, finding(line = index + 1), inline = true, commentId = id)
            }
        stores.runs += run to findings
    }

    private fun up(count: Int = 1) = CommentSignals(thumbsUp = count, thumbsDown = 0, resolved = false)

    private fun down(count: Int = 1) = CommentSignals(thumbsUp = 0, thumbsDown = count, resolved = false)

    @Test
    fun `records what people made of each comment, and adds it to the counters of the day of its review`() {
        review("run-1", MORNING, listOf(900, 901, 902))
        signals[900] = up()
        signals[901] = down()
        signals[902] = CommentSignals(thumbsUp = 0, thumbsDown = 0, resolved = false)

        collector().collect(closing) shouldBe 2

        asked shouldContainExactly listOf(3)
        stores.feedback shouldContainExactly
            mapOf(("run-1" to 0) to Feedback.ACCEPTED, ("run-1" to 1) to Feedback.REJECTED)
        stores.feedbackCounts shouldContainExactly listOf(AddedFeedback(7, "2026-11-08", accepted = 1, rejected = 1))
    }

    @Test
    fun `adds the feedback of each review to the day that review started on`() {
        review("run-1", Instant.parse("2026-11-07T23:59:59Z"), listOf(900))
        review("run-2", MORNING, listOf(910, 911))
        signals[900] = up()
        signals[910] = down()
        signals[911] = CommentSignals(thumbsUp = 0, thumbsDown = 0, resolved = true)

        collector().collect(closing) shouldBe 3

        stores.feedbackCounts shouldContainExactlyInAnyOrder
            listOf(
                AddedFeedback(7, "2026-11-07", accepted = 1, rejected = 0),
                AddedFeedback(7, "2026-11-08", accepted = 1, rejected = 1),
            )
    }

    @Test
    fun `asks GitHub nothing when no review of the pull request has an inline comment it could link`() {
        review("run-1", MORNING, listOf(null))
        review("run-2", MORNING, listOf(920), pullRequest = 4)

        collector().collect(closing) shouldBe 0

        asked.shouldBeEmpty()
        stores.feedbackCounts.shouldBeEmpty()
    }

    @Test
    fun `changes nothing when the job is replayed`() {
        review("run-1", MORNING, listOf(900))
        signals[900] = up()
        collector().collect(closing)

        collector().collect(closing) shouldBe 0

        stores.feedbackCounts shouldContainExactly listOf(AddedFeedback(7, "2026-11-08", accepted = 1, rejected = 0))
    }

    @Test
    fun `moves a comment between the counters when people changed their mind before it closed again`() {
        review("run-1", MORNING, listOf(900))
        signals[900] = up()
        collector().collect(closing)
        signals[900] = CommentSignals(thumbsUp = 1, thumbsDown = 2, resolved = true)

        collector().collect(closing) shouldBe 1

        stores.feedback.getValue("run-1" to 0) shouldBe Feedback.REJECTED
        stores.feedbackCounts.last() shouldBe AddedFeedback(7, "2026-11-08", accepted = -1, rejected = 1)
    }

    @Test
    fun `takes back the feedback of a comment GitHub no longer has`() {
        review("run-1", MORNING, listOf(900))
        signals[900] = down()
        collector().collect(closing)
        signals.clear()

        collector().collect(closing) shouldBe 1

        stores.feedback.getValue("run-1" to 0) shouldBe Feedback.NONE
        stores.feedbackCounts.last() shouldBe AddedFeedback(7, "2026-11-08", accepted = 0, rejected = -1)
    }

    @Test
    fun `leaves uncounted a feedback another attempt recorded since it was read`() {
        review("run-1", MORNING, listOf(900))
        signals[900] = up()
        collector().collect(closing)
        val stale =
            object : FeedbackStore by stores {
                override fun commentedFindings(
                    repoId: Long,
                    number: Int,
                ) = stores.commentedFindings(repoId, number).map { it.copy(feedback = Feedback.NONE) }
            }

        collector(stale).collect(closing) shouldBe 0

        stores.feedbackCounts shouldContainExactly listOf(AddedFeedback(7, "2026-11-08", accepted = 1, rejected = 0))
    }

    @Test
    fun `writes no counter for a day whose changes cancel out`() {
        review("run-1", MORNING, listOf(900, 901))
        signals[900] = up()
        collector().collect(closing)
        signals.clear()
        signals[901] = up()

        collector().collect(closing) shouldBe 2

        stores.feedbackCounts shouldContainExactly listOf(AddedFeedback(7, "2026-11-08", accepted = 1, rejected = 0))
    }

    @Test
    fun `reads nothing from GitHub for a suspended installation, or one FirstPass no longer knows`() {
        review("run-1", MORNING, listOf(900))
        stores.installations[42] = stores.installations.getValue(42).copy(suspended = true)

        collector().collect(closing) shouldBe 0
        stores.installations.remove(42)
        collector().collect(closing) shouldBe 0

        asked.shouldBeEmpty()
        stores.feedbackCounts.shouldBeEmpty()
    }

    private companion object {
        val MORNING: Instant = Instant.parse("2026-11-08T09:00:00Z")
    }
}
