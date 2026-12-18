package io.github.yassineh04.firstpass.core.diff

import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.property.Arb
import io.kotest.property.arbitrary.bind
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.map
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test

/** Property-based tests on random patches: narrowing only ever removes whole hunks, never renumbers a line. */
class IncrementalScopePropertyTest {
    @Test
    fun `keeps every hunk of a pull request whose whole diff changed since the last review`() {
        runBlocking {
            checkAll(ITERATIONS, everyHunkChanges) { generated ->
                val pullRequest = file(generated.patch)

                IncrementalScope.narrow(listOf(pullRequest), listOf(pullRequest)) shouldContainExactly
                    listOf(pullRequest)
            }
        }
    }

    @Test
    fun `keeps hunks of the pull request unchanged, with their line numbers, whatever changed since`() {
        runBlocking {
            checkAll(ITERATIONS, GeneratedDiffs.diffs, GeneratedDiffs.diffs) { pullRequest, since ->
                val original = HunkParser.parse(pullRequest.patch)

                for (narrowed in IncrementalScope.narrow(listOf(file(pullRequest.patch)), listOf(file(since.patch)))) {
                    original shouldContainAll HunkParser.parse(narrowed.patch.orEmpty())
                }
            }
        }
    }

    private fun file(patch: String) = DiffFile("Generated.kt", FileStatus.MODIFIED, patch)

    private companion object {
        const val ITERATIONS = 500

        /** Random patches where every hunk adds or removes at least one line, as git writes them. */
        val everyHunkChanges =
            Arb.bind(
                Arb.list(GeneratedDiffs.segments.map(::withAChange), 1..4),
                Arb.list(GeneratedDiffs.lineText, 0..3),
            ) { segments, tail -> GeneratedDiffs.build(segments, tail) }

        fun withAChange(segment: Segment): Segment =
            if (segment.edits.any { it !is Keep }) {
                segment
            } else {
                segment.copy(edits = listOf(Add(segment.edits.first().text)) + segment.edits.drop(1))
            }
    }
}
