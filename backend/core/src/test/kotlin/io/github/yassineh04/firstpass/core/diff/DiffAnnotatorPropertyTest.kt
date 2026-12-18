package io.github.yassineh04.firstpass.core.diff

import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test

/**
 * Property-based tests: random files and random edits produce a patch whose expected
 * old and new files are known. Every number the annotator gives must point to the right line.
 */
class DiffAnnotatorPropertyTest {
    @Test
    fun `every numbered line points to the right line of the old and new files`() {
        runBlocking {
            checkAll(ITERATIONS, generatedDiffs) { generated ->
                for (line in annotate(generated).hunks.flatMap { it.lines }) {
                    when (line) {
                        is AddedLine -> {
                            generated.newLines[line.newLine - 1] shouldBe line.content
                        }

                        is RemovedLine -> {
                            generated.oldLines[line.oldLine - 1] shouldBe line.content
                        }

                        is ContextLine -> {
                            generated.newLines[line.newLine - 1] shouldBe line.content
                            generated.oldLines[line.oldLine - 1] shouldBe line.content
                        }
                    }
                }
            }
        }
    }

    @Test
    fun `every number in the rendered text points to the right line of the new file`() {
        runBlocking {
            checkAll(ITERATIONS, generatedDiffs) { generated ->
                for (renderedLine in annotate(generated).render().lines()) {
                    val match = NUMBERED_LINE.matchEntire(renderedLine) ?: continue
                    val (number, content) = match.destructured
                    generated.newLines[number.toInt() - 1] shouldBe content
                }
            }
        }
    }

    @Test
    fun `added lines are always commentable, context lines only with diff_context`() {
        runBlocking {
            checkAll(ITERATIONS, generatedDiffs) { generated ->
                val annotated = annotate(generated)
                for (line in annotated.hunks.flatMap { it.lines }) {
                    when (line) {
                        is AddedLine -> annotated.isCommentable(line.newLine, CommentOn.ADDED_LINES) shouldBe true
                        is ContextLine -> annotated.isCommentable(line.newLine, CommentOn.DIFF_CONTEXT) shouldBe true
                        is RemovedLine -> Unit
                    }
                }
            }
        }
    }

    private fun annotate(generated: GeneratedDiff): AnnotatedFile =
        DiffAnnotator.annotate(DiffFile("Generated.kt", FileStatus.MODIFIED, generated.patch)).shouldNotBeNull()

    private companion object {
        const val ITERATIONS = 500
        val NUMBERED_LINE = Regex("""^[+ ] (\d+) \| (.*)$""")
        val generatedDiffs = GeneratedDiffs.diffs
    }
}
