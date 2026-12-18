package io.github.yassineh04.firstpass.core.diff

import io.kotest.property.Arb
import io.kotest.property.arbitrary.Codepoint
import io.kotest.property.arbitrary.bind
import io.kotest.property.arbitrary.choice
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.map
import io.kotest.property.arbitrary.printableAscii
import io.kotest.property.arbitrary.string

/** A random patch, with the old and new files it was made from, for property-based tests. */
internal data class GeneratedDiff(
    val patch: String,
    val oldLines: List<String>,
    val newLines: List<String>,
)

internal sealed interface Edit {
    val text: String
}

internal data class Keep(
    override val text: String,
) : Edit

internal data class Add(
    override val text: String,
) : Edit

internal data class Remove(
    override val text: String,
) : Edit

/** Unchanged lines left out of the patch, then one hunk of edits. */
internal data class Segment(
    val gap: List<String>,
    val edits: List<Edit>,
)

internal object GeneratedDiffs {
    val lineText: Arb<String> = Arb.string(0..12, Codepoint.printableAscii())

    val edits: Arb<Edit> =
        Arb.choice(
            lineText.map<String, Edit> { Keep(it) },
            lineText.map<String, Edit> { Add(it) },
            lineText.map<String, Edit> { Remove(it) },
        )

    val segments: Arb<Segment> =
        Arb.bind(Arb.list(lineText, 0..4), Arb.list(edits, 1..8)) { gap, edits -> Segment(gap, edits) }

    val diffs: Arb<GeneratedDiff> =
        Arb.bind(Arb.list(segments, 1..4), Arb.list(lineText, 0..3)) { segments, tail -> build(segments, tail) }

    fun build(
        segments: List<Segment>,
        tail: List<String>,
    ): GeneratedDiff {
        val oldLines = mutableListOf<String>()
        val newLines = mutableListOf<String>()
        val patch = StringBuilder()
        for (segment in segments) {
            oldLines += segment.gap
            newLines += segment.gap
            val oldCount = segment.edits.count { it !is Add }
            val newCount = segment.edits.count { it !is Remove }
            // Unified diff convention: an empty side points at the line before the change.
            val oldStart = if (oldCount == 0) oldLines.size else oldLines.size + 1
            val newStart = if (newCount == 0) newLines.size else newLines.size + 1
            patch.append("@@ -$oldStart,$oldCount +$newStart,$newCount @@\n")
            for (edit in segment.edits) {
                when (edit) {
                    is Keep -> {
                        patch.append(' ').append(edit.text).append('\n')
                        oldLines += edit.text
                        newLines += edit.text
                    }

                    is Add -> {
                        patch.append('+').append(edit.text).append('\n')
                        newLines += edit.text
                    }

                    is Remove -> {
                        patch.append('-').append(edit.text).append('\n')
                        oldLines += edit.text
                    }
                }
            }
        }
        oldLines += tail
        newLines += tail
        return GeneratedDiff(patch.toString().removeSuffix("\n"), oldLines, newLines)
    }
}
