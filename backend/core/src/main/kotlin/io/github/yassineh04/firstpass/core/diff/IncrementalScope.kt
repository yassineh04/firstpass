package io.github.yassineh04.firstpass.core.diff

/**
 * What an incremental review sends: the hunks of the pull request's own diff that touch a line
 * changed since the last reviewed commit. Line numbers stay those of the pull request's diff, so
 * every comment lands on a line GitHub accepts, and the model sees each change in its hunk.
 *
 * A line counts as touched when it was added since the last review, or when lines were removed
 * right next to it. A file of the comparison without a patch (binary, or too large for GitHub)
 * keeps its whole pull request diff.
 */
object IncrementalScope {
    /** [pullRequest] narrowed to what [sinceReviewed], the diff from the last reviewed commit to the head, touches. */
    fun narrow(
        pullRequest: List<DiffFile>,
        sinceReviewed: List<DiffFile>,
    ): List<DiffFile> {
        val changes = sinceReviewed.associateBy { it.path }
        return pullRequest.mapNotNull { file ->
            val change = changes[file.path] ?: return@mapNotNull null
            val patch = file.patch
            val changePatch = change.patch
            when {
                patch == null || changePatch == null -> file
                else -> narrowed(patch, touchedLines(changePatch))?.let { file.copy(patch = it) }
            }
        }
    }

    /** The hunks of [patch] whose lines include a touched one, as GitHub wrote them; null when none does. */
    private fun narrowed(
        patch: String,
        touched: Set<Int>,
    ): String? {
        val kept =
            hunkTexts(patch).filter { text ->
                HunkParser.parse(text).any { hunk -> newSideLines(hunk).any { it in touched } }
            }
        return kept.takeIf { it.isNotEmpty() }?.joinToString("\n")
    }

    /** The text of each hunk, from its `@@` header to the next one; anything before the first header is left out. */
    private fun hunkTexts(patch: String): List<String> {
        val hunks = mutableListOf<MutableList<String>>()
        for (line in patch.split("\n")) {
            when {
                line.startsWith("@@") -> hunks += mutableListOf(line)
                hunks.isNotEmpty() -> hunks.last() += line
            }
        }
        return hunks.map { it.joinToString("\n") }
    }

    /**
     * The lines of the new file a hunk shows. A hunk that only removes lines shows none: it stands
     * between the line its header names and the next one.
     */
    private fun newSideLines(hunk: Hunk): Set<Int> {
        val lines =
            hunk.lines.mapNotNullTo(mutableSetOf()) {
                when (it) {
                    is AddedLine -> it.newLine
                    is ContextLine -> it.newLine
                    is RemovedLine -> null
                }
            }
        return lines.ifEmpty { setOf(hunk.newStart, hunk.newStart + 1) }
    }

    /** The lines of the new file that [patch] added, and the two lines around each place where it removed some. */
    private fun touchedLines(patch: String): Set<Int> {
        val touched = mutableSetOf<Int>()
        for (hunk in HunkParser.parse(patch)) {
            // The next line of the new file; a hunk that shows none starts after the line its header names.
            var next = if (hunk.newCount == 0) hunk.newStart + 1 else hunk.newStart
            for (line in hunk.lines) {
                when (line) {
                    is AddedLine -> {
                        touched += line.newLine
                        next = line.newLine + 1
                    }

                    is ContextLine -> {
                        next = line.newLine + 1
                    }

                    is RemovedLine -> {
                        touched += next - 1
                        touched += next
                    }
                }
            }
        }
        return touched
    }
}
