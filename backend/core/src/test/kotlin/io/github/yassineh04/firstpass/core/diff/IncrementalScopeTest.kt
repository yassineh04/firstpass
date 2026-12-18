package io.github.yassineh04.firstpass.core.diff

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class IncrementalScopeTest {
    @Test
    fun `keeps only the hunks of the pull request that a change since the last review touches`() {
        val since = file("@@ -21,2 +21,3 @@\n fun f() {\n+    val x = g()\n     return")

        IncrementalScope.narrow(listOf(file(PULL_REQUEST)), listOf(since)) shouldContainExactly
            listOf(file(SECOND_HUNK))
    }

    @Test
    fun `drops a file that did not change since the last review`() {
        val other = DiffFile("Other.kt", FileStatus.MODIFIED, "@@ -1,1 +1,2 @@\n a\n+b")

        IncrementalScope.narrow(listOf(file(PULL_REQUEST), other), listOf(other)) shouldContainExactly listOf(other)
    }

    @Test
    fun `drops a file whose changes since the last review are outside the diff of the pull request`() {
        // Line 40 was changed, then changed back to what the base branch has: the pull request no longer shows it.
        val since = file("@@ -40,1 +40,1 @@\n-    val y = 2\n+    val y = 1")

        IncrementalScope.narrow(listOf(file(PULL_REQUEST)), listOf(since)).shouldBeEmpty()
    }

    @Test
    fun `keeps a hunk where lines were only removed since the last review`() {
        val since = file("@@ -22,3 +22,2 @@\n     val x = g()\n-    debug()\n     return")

        IncrementalScope.narrow(listOf(file(PULL_REQUEST)), listOf(since)) shouldContainExactly
            listOf(file(SECOND_HUNK))
    }

    @Test
    fun `keeps the last hunk when the end of the file was removed since the last review`() {
        val pullRequest = file("@@ -5,2 +5,3 @@\n line5\n+line6\n line7")
        val since = file("@@ -8,1 +7,0 @@\n-line8")

        IncrementalScope.narrow(listOf(pullRequest), listOf(since)) shouldContainExactly listOf(pullRequest)
    }

    @Test
    fun `keeps the whole file when the comparison shows no patch for it`() {
        IncrementalScope.narrow(listOf(file(PULL_REQUEST)), listOf(file(patch = null))) shouldContainExactly
            listOf(file(PULL_REQUEST))
    }

    @Test
    fun `keeps a changed file that has no patch, so that the summary still lists it as skipped`() {
        val binary = DiffFile("logo.png", FileStatus.MODIFIED, patch = null)

        IncrementalScope.narrow(listOf(binary), listOf(binary)) shouldContainExactly listOf(binary)
    }

    @Test
    fun `keeps the text of a kept hunk as GitHub sent it, with its end-of-file marker`() {
        val last = "@@ -30,2 +30,2 @@\n fun h() =\n-    1\n+    2\n\\ No newline at end of file"
        val since = file("@@ -31,1 +31,1 @@\n-    1\n+    2\n\\ No newline at end of file")

        IncrementalScope.narrow(listOf(file("$PULL_REQUEST\n$last")), listOf(since)).single().patch shouldBe last
    }

    @Test
    fun `matches files by their path in the head commit, after a rename`() {
        val renamed = DiffFile(PATH, FileStatus.RENAMED, PULL_REQUEST, previousPath = "Old.kt")
        val since = DiffFile(PATH, FileStatus.RENAMED, "@@ -2,0 +2,1 @@\n+import a.B", previousPath = "Old.kt")

        IncrementalScope.narrow(listOf(renamed), listOf(since)) shouldContainExactly
            listOf(renamed.copy(patch = FIRST_HUNK))
    }

    private fun file(patch: String?) = DiffFile(PATH, FileStatus.MODIFIED, patch)

    private companion object {
        const val PATH = "src/A.kt"
        const val FIRST_HUNK = "@@ -1,3 +1,4 @@\n package demo\n+import a.B\n \n class A"
        const val SECOND_HUNK = "@@ -20,3 +21,4 @@\n fun f() {\n+    val x = g()\n     return\n }"
        const val PULL_REQUEST = "$FIRST_HUNK\n$SECOND_HUNK"
    }
}
