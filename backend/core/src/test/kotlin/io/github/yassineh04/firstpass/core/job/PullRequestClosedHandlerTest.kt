package io.github.yassineh04.firstpass.core.job

import io.github.yassineh04.firstpass.core.finding.CommentSignals
import io.github.yassineh04.firstpass.core.github.CommentFeedbackPort
import io.github.yassineh04.firstpass.core.publish.finding
import io.github.yassineh04.firstpass.core.store.FindingRecord
import io.github.yassineh04.firstpass.core.store.PullRequestState
import io.github.yassineh04.firstpass.core.store.ReviewRunRecord
import io.github.yassineh04.firstpass.core.store.RunStatus
import io.github.yassineh04.firstpass.core.webhook.Job
import io.github.yassineh04.firstpass.core.webhook.ReviewTrigger
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class PullRequestClosedHandlerTest {
    private val stores = MemoryStores()
    private val asked = mutableListOf<Int>()
    private val github =
        CommentFeedbackPort { _, _, number ->
            asked += number
            mapOf(900L to CommentSignals(thumbsUp = 1, thumbsDown = 0, resolved = false))
        }
    private val handler = PullRequestClosedHandler(stores, FeedbackCollector(stores, stores, github, stores))
    private val closing = Job.PullRequestClosed("delivery-5", RECEIVED_AT, 42, SANDBOX, pullRequest = 3, merged = true)

    @Test
    fun `remembers when the pull request was closed, keeping everything else`() {
        val state = PullRequestState(7, 3, lastReviewedSha = "head1", fingerprints = setOf("f1"))
        stores.states[7L to 3] = state

        handler.handle(closing) shouldBe JobOutcome.ClosingRecorded(known = true, feedbackChanged = 0)

        stores.states.getValue(7L to 3) shouldBe state.copy(closedAt = RECEIVED_AT)
    }

    @Test
    fun `then collects the feedback on the inline comments of its reviews`() {
        stores.states[7L to 3] = PullRequestState(7, 3, lastReviewedSha = "head1")
        val run =
            ReviewRunRecord(
                "run-1",
                7,
                3,
                "head1",
                ReviewTrigger.OPENED,
                RunStatus.PUBLISHED,
                RECEIVED_AT,
                RECEIVED_AT,
                1_000,
                emptyList(),
                1,
                0,
                1,
                0,
            )
        stores.runs += run to listOf(FindingRecord("run-1", 0, finding(), inline = true, commentId = 900))

        handler.handle(closing) shouldBe JobOutcome.ClosingRecorded(known = true, feedbackChanged = 1)

        stores.feedbackCounts shouldContainExactly listOf(AddedFeedback(7, "2026-11-08", accepted = 1, rejected = 0))
    }

    @Test
    fun `writes nothing and reads nothing for a pull request FirstPass never reviewed`() {
        handler.handle(closing) shouldBe JobOutcome.ClosingRecorded(known = false, feedbackChanged = 0)

        stores.states.shouldBeEmpty()
        asked.shouldBeEmpty()
    }
}
