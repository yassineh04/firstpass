package io.github.yassineh04.firstpass.core.finding

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class FeedbackTest {
    @Test
    fun `accepts a comment with more thumbs up than down, resolved or not`() {
        Feedback.of(CommentSignals(thumbsUp = 2, thumbsDown = 1, resolved = false)) shouldBe Feedback.ACCEPTED
        Feedback.of(CommentSignals(thumbsUp = 1, thumbsDown = 0, resolved = true)) shouldBe Feedback.ACCEPTED
    }

    @Test
    fun `rejects a comment with more thumbs down than up, even when its thread was resolved`() {
        Feedback.of(CommentSignals(thumbsUp = 0, thumbsDown = 1, resolved = false)) shouldBe Feedback.REJECTED
        Feedback.of(CommentSignals(thumbsUp = 1, thumbsDown = 2, resolved = true)) shouldBe Feedback.REJECTED
    }

    @Test
    fun `lets a resolved thread accept a comment whose votes are tied, no votes included`() {
        Feedback.of(CommentSignals(thumbsUp = 0, thumbsDown = 0, resolved = true)) shouldBe Feedback.ACCEPTED
        Feedback.of(CommentSignals(thumbsUp = 1, thumbsDown = 1, resolved = true)) shouldBe Feedback.ACCEPTED
    }

    @Test
    fun `gives no feedback to a tied comment left unresolved, or to one GitHub no longer has`() {
        Feedback.of(CommentSignals(thumbsUp = 0, thumbsDown = 0, resolved = false)) shouldBe Feedback.NONE
        Feedback.of(CommentSignals(thumbsUp = 3, thumbsDown = 3, resolved = false)) shouldBe Feedback.NONE
        Feedback.of(null) shouldBe Feedback.NONE
    }
}
