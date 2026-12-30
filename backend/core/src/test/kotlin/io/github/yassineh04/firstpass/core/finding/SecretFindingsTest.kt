package io.github.yassineh04.firstpass.core.finding

import io.github.yassineh04.firstpass.core.diff.DiffAnnotator
import io.github.yassineh04.firstpass.core.diff.DiffFile
import io.github.yassineh04.firstpass.core.diff.FileStatus
import io.github.yassineh04.firstpass.core.redaction.SecretRedactor
import io.github.yassineh04.firstpass.core.settings.ReviewLanguage
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.junit.jupiter.api.Test

class SecretFindingsTest {
    private val awsKey = listOf("AK", "IA", "W".repeat(16)).joinToString("")

    private val redacted =
        SecretRedactor.redact(
            DiffAnnotator
                .annotate(DiffFile("src/Config.kt", FileStatus.ADDED, "@@ -0,0 +1 @@\n+val key = \"$awsKey\""))
                .shouldNotBeNull(),
        )

    @Test
    fun `turns a detected secret into a critical security finding that never repeats the value`() {
        val finding = SecretFindings.of(redacted.secrets, listOf(redacted.file), ReviewLanguage.EN).single()

        finding.severity shouldBe Severity.CRITICAL
        finding.category shouldBe Category.SECURITY
        finding.line shouldBe 1
        finding.confidence shouldBe 1.0
        finding.title shouldBe "Possible secret in the code"
        finding.body shouldContain "an AWS access key"
        listOf(finding.title, finding.body).forEach { it shouldNotContain awsKey }
        finding.fingerprint shouldBe
            Fingerprint.of(
                "src/Config.kt",
                Category.SECURITY,
                "Possible secret in the code",
                "val key = \"[REDACTED:aws-access-key]\"",
            )
    }

    @Test
    fun `drops a security finding of the model that covers the line of a secret, and keeps every other one`() {
        val secret =
            SecretFindings
                .of(
                    redacted.secrets,
                    listOf(redacted.file),
                    ReviewLanguage.EN,
                ).single()
                .copy(line = 5)
        val sameLine = modelFinding("src/Config.kt", line = 5, Category.SECURITY)
        val startsThere = modelFinding("src/Config.kt", line = 7, Category.SECURITY, startLine = 5)
        val endsThere = modelFinding("src/Config.kt", line = 5, Category.SECURITY, startLine = 3)
        val lineBefore = modelFinding("src/Config.kt", line = 4, Category.SECURITY, startLine = 2)
        val lineAfter = modelFinding("src/Config.kt", line = 6, Category.SECURITY)
        val otherCategory = modelFinding("src/Config.kt", line = 5, Category.BUG)
        val otherFile = modelFinding("src/Other.kt", line = 5, Category.SECURITY)

        SecretFindings.withoutRepeats(
            listOf(sameLine, startsThere, endsThere, lineBefore, lineAfter, otherCategory, otherFile),
            listOf(secret),
        ) shouldContainExactly listOf(lineBefore, lineAfter, otherCategory, otherFile)
    }

    @Test
    fun `writes the finding in French when asked`() {
        val finding = SecretFindings.of(redacted.secrets, listOf(redacted.file), ReviewLanguage.FR).single()

        finding.title shouldBe "Secret possible dans le code"
        finding.body shouldContain "une clé d'accès AWS"
    }

    private fun modelFinding(
        path: String,
        line: Int,
        category: Category,
        startLine: Int? = null,
    ) = Finding(
        path = path,
        startLine = startLine,
        line = line,
        severity = Severity.MINOR,
        category = category,
        title = "Hardcoded credential",
        body = "Explained.",
        suggestion = null,
        confidence = 0.8,
        fingerprint = "$path:$line:$category",
    )
}
