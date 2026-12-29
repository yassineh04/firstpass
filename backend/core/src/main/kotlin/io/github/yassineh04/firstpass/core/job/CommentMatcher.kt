package io.github.yassineh04.firstpass.core.job

import io.github.yassineh04.firstpass.core.github.InlineComment
import io.github.yassineh04.firstpass.core.github.PostedComment

/**
 * Which comment GitHub created for each inline comment of a review FirstPass published. GitHub does
 * not return the ids when it creates the review, and its list of the review's comments has no
 * documented order. A comment is found at its place (path, first and last lines) and, among the
 * comments at the same place, by its body, then in the order of the list. Each listed comment
 * matches one comment sent at most.
 */
internal object CommentMatcher {
    /** For each comment of [sent], in order, its comment among [listed], or null when GitHub did not list it. */
    fun match(
        sent: List<InlineComment>,
        listed: List<PostedComment>,
    ): List<PostedComment?> {
        val left = listed.toMutableList()
        return sent.map { comment ->
            val here = left.filter { it.isAt(comment) }
            val found = here.firstOrNull { it.body == comment.body } ?: here.firstOrNull()
            found?.also { left.remove(it) }
        }
    }

    private fun PostedComment.isAt(comment: InlineComment) =
        path == comment.path && line == comment.line && startLine == comment.startLine
}
