package io.github.yassineh04.firstpass.core.finding

/** What people said of one inline comment on GitHub: its thumbs up and down, and whether its thread is resolved. */
data class CommentSignals(
    val thumbsUp: Int,
    val thumbsDown: Int,
    val resolved: Boolean,
)

/**
 * What people made of one inline comment, read when its pull request closes (ADR 0024). NONE until
 * then, and for a comment nobody reacted to.
 */
enum class Feedback {
    NONE,
    ACCEPTED,
    REJECTED,
    ;

    companion object {
        /**
         * More thumbs up than down accepts the comment, more down than up rejects it: the votes win
         * over the state of the thread. When the votes are tied, none at all included, a resolved
         * thread accepts it. A comment GitHub no longer has gets no feedback.
         */
        fun of(signals: CommentSignals?): Feedback =
            when {
                signals == null -> NONE
                signals.thumbsUp > signals.thumbsDown -> ACCEPTED
                signals.thumbsDown > signals.thumbsUp -> REJECTED
                signals.resolved -> ACCEPTED
                else -> NONE
            }
    }
}
