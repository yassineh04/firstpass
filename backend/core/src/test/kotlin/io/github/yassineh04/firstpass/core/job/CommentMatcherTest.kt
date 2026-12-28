package io.github.yassineh04.firstpass.core.job

import io.github.yassineh04.firstpass.core.github.InlineComment
import io.github.yassineh04.firstpass.core.github.PostedComment
import io.kotest.matchers.collections.shouldContainExactly
import org.junit.jupiter.api.Test

class CommentMatcherTest {
    private fun sent(
        path: String,
        line: Int,
        body: String,
        startLine: Int? = null,
    ) = InlineComment(path, line, startLine, body)

    private fun posted(
        id: Long,
        comment: InlineComment,
        body: String = comment.body,
    ) = PostedComment(id, comment.path, comment.line, comment.startLine, body, "https://github.com/c/$id")

    @Test
    fun `finds each comment sent at its place, whatever the order GitHub lists them in`() {
        val first = sent("src/A.kt", 3, "First")
        val second = sent("src/B.kt", 8, "Second")

        val matched = CommentMatcher.match(listOf(first, second), listOf(posted(21, second), posted(20, first)))

        matched.map { it?.id } shouldContainExactly listOf(20L, 21L)
    }

    @Test
    fun `tells comments at the same place apart by their body`() {
        val bug = sent("src/A.kt", 3, "A bug")
        val risk = sent("src/A.kt", 3, "A risk")

        val matched = CommentMatcher.match(listOf(bug, risk), listOf(posted(31, risk), posted(30, bug)))

        matched.map { it?.id } shouldContainExactly listOf(30L, 31L)
    }

    @Test
    fun `falls back to the order of the list when GitHub changed the bodies`() {
        val bug = sent("src/A.kt", 3, "A bug\n")
        val risk = sent("src/A.kt", 3, "A risk\n")

        val matched =
            CommentMatcher.match(
                listOf(bug, risk),
                listOf(posted(40, bug, body = "A bug\r\n"), posted(41, risk, body = "A risk\r\n")),
            )

        matched.map { it?.id } shouldContainExactly listOf(40L, 41L)
    }

    @Test
    fun `tells a comment on several lines from one on its last line only`() {
        val range = sent("src/A.kt", 12, "Range", startLine = 10)
        val single = sent("src/A.kt", 12, "Single")

        val matched =
            CommentMatcher.match(
                listOf(range, single),
                listOf(posted(51, single, body = "changed"), posted(50, range, body = "changed")),
            )

        matched.map { it?.id } shouldContainExactly listOf(50L, 51L)
    }

    @Test
    fun `leaves a comment GitHub does not list without a match, and uses each listed comment once`() {
        val first = sent("src/A.kt", 3, "Same")
        val second = sent("src/A.kt", 3, "Same")
        val elsewhere = sent("src/C.kt", 1, "Elsewhere")

        val matched = CommentMatcher.match(listOf(first, second, elsewhere), listOf(posted(60, first)))

        matched.map { it?.id } shouldContainExactly listOf(60L, null, null)
    }
}
