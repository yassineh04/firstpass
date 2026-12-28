package io.github.yassineh04.firstpass.persistence

import io.github.yassineh04.firstpass.core.dashboard.RunCursor
import io.github.yassineh04.firstpass.core.finding.Category
import io.github.yassineh04.firstpass.core.finding.Feedback
import io.github.yassineh04.firstpass.core.finding.Finding
import io.github.yassineh04.firstpass.core.finding.Severity
import io.github.yassineh04.firstpass.core.review.ProviderUsage
import io.github.yassineh04.firstpass.core.store.FindingRecord
import io.github.yassineh04.firstpass.core.store.ReviewRunRecord
import io.github.yassineh04.firstpass.core.store.RunStatus
import io.github.yassineh04.firstpass.core.webhook.ReviewTrigger
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset

class DynamoReviewRunStoreTest {
    private val table = DynamoLocal.freshTable()
    private val store = DynamoReviewRunStore(table, Clock.fixed(T0.plus(Duration.ofDays(1)), ZoneOffset.UTC))

    private fun run(
        runId: String = "delivery-1",
        receivedAt: Instant = T0,
    ) = ReviewRunRecord(
        runId = runId,
        repoId = 7,
        pullRequest = 3,
        headSha = "head1",
        trigger = ReviewTrigger.SYNCHRONIZE,
        status = RunStatus.PUBLISHED,
        receivedAt = receivedAt,
        startedAt = receivedAt.plusMillis(1500),
        durationMs = 12_000,
        usage = listOf(ProviderUsage("gemini", "model-a", 2, 3000, 400), ProviderUsage("groq", null, 1, 500, 80)),
        filesReviewed = 4,
        filesSkipped = 1,
        findingsPosted = 2,
        findingsSummarized = 28,
    )

    private fun findings(
        runId: String,
        count: Int,
    ) = List(count) { index ->
        val finding =
            Finding(
                path = "src/A.kt",
                startLine = if (index == 0) 10 else null,
                line = 12,
                severity = Severity.MAJOR,
                category = Category.SECURITY,
                title = "Finding $index",
                body = "Explains finding $index.",
                suggestion = if (index == 0) "val x = 1" else null,
                confidence = 0.85,
                fingerprint = "f$index",
            )
        FindingRecord(runId, index, finding, inline = index < 2)
    }

    @Test
    fun `saves a run under its reception time, with its 30 findings in order`() {
        store.save(run(), findings("delivery-1", 30))

        val item = table.items("REPO#7", "RUN#").single()
        item.string("sk") shouldBe "RUN#2026-11-09T10:00:00.000Z#delivery-1"
        item.string("status") shouldBe "PUBLISHED"
        item.string("trigger") shouldBe "SYNCHRONIZE"
        item.string("startedAt") shouldBe "2026-11-09T10:00:01.500Z"
        item.int("findingsSummarized") shouldBe 28
        item.getValue("usage").l().map { it.m().getValue("provider").s() } shouldContainExactly listOf("gemini", "groq")
        item.long("expiresAt") shouldBe T0.plus(Duration.ofDays(180)).epochSecond

        val stored = table.items("RUN#delivery-1", "FINDING#")
        stored.map { it.string("sk") } shouldContainExactly (0 until 30).map { "FINDING#" + "$it".padStart(3, '0') }
        stored.first().string("suggestion") shouldBe "val x = 1"
        stored.first().int("startLine") shouldBe 10
        stored.map { it.flag("inline") }.count { it } shouldBe 2
        stored.last().string("feedback") shouldBe "none"
    }

    @Test
    fun `keeps the GitHub comment of an inline finding and its feedback, and reads them back`() {
        val url = "https://github.com/octo/sandbox/pull/3#discussion_r5000000001"
        val (commented, unlinked) = findings("delivery-1", 2)
        val records =
            listOf(commented.copy(commentId = 5_000_000_001, commentUrl = url, feedback = Feedback.ACCEPTED), unlinked)

        store.save(run(), records)

        val stored = table.items("RUN#delivery-1", "FINDING#")
        stored.first().long("commentId") shouldBe 5_000_000_001
        stored.first().string("commentUrl") shouldBe url
        stored.first().string("feedback") shouldBe "accepted"
        stored.last().containsKey("commentId") shouldBe false
        store.findings("delivery-1") shouldBe records
    }

    @Test
    fun `finds the runs of a pull request through GSI1, newest first`() {
        // With Instant.toString, "10:00:00Z" would sort after "10:00:00.500Z".
        store.save(run("first", T0), emptyList())
        store.save(run("second", T0.plusMillis(500)), emptyList())

        val newestFirst =
            DynamoLocal.client
                .query {
                    it
                        .tableName(table.name)
                        .indexName("GSI1")
                        .keyConditionExpression("gsi1pk = :pr")
                        .expressionAttributeValues(mapOf(":pr" to Values.s("PR#7#3")))
                        .scanIndexForward(false)
                }.items()
        newestFirst.map { it.string("runId") } shouldContainExactly listOf("second", "first")
    }

    @Test
    fun `overwrites the run of a replayed job and deletes the findings it no longer has`() {
        store.save(run(), findings("delivery-1", 5))

        store.save(run().copy(status = RunStatus.NOTHING_NEW), findings("delivery-1", 2))

        table.items("REPO#7", "RUN#").single().string("status") shouldBe "NOTHING_NEW"
        table.items("RUN#delivery-1").map { it.string("sk") } shouldContainExactly
            listOf("FINDING#000", "FINDING#001", "META")
    }

    @Test
    fun `finds a run from its id alone, through its pointer, then reads its findings back in order`() {
        store.save(run(), findings("delivery-1", 3))

        table.items("RUN#delivery-1", "META").single().let {
            it.long("repoId") shouldBe 7
            it.string("runKey") shouldBe "RUN#2026-11-09T10:00:00.000Z#delivery-1"
            it.long("expiresAt") shouldBe T0.plus(Duration.ofDays(180)).epochSecond
        }
        store.run("delivery-1") shouldBe run()
        store.findings("delivery-1") shouldBe findings("delivery-1", 3)
        store.run("unknown").shouldBeNull()
        store.findings("unknown").shouldBeEmpty()
    }

    @Test
    fun `lists the runs of one repository newest first, a page at a time`() {
        (0 until 5).forEach { store.save(run("run-$it", T0.plusSeconds(it.toLong())), emptyList()) }
        store.save(run("elsewhere", T0.plusSeconds(60)).copy(repoId = 9), emptyList())

        val first = store.runs(7, after = null, limit = 2)
        val second = store.runs(7, after = first.next, limit = 2)
        val last = store.runs(7, after = second.next, limit = 2)

        first.runs.map { it.runId } shouldContainExactly listOf("run-4", "run-3")
        first.next shouldBe RunCursor(T0.plusSeconds(3), "run-3")
        second.runs.map { it.runId } shouldContainExactly listOf("run-2", "run-1")
        last.runs.map { it.runId } shouldContainExactly listOf("run-0")
        last.next.shouldBeNull()
        first.runs.first() shouldBe run("run-4", T0.plusSeconds(4))
    }

    @Test
    fun `hides a run past its expiry, before DynamoDB's TTL deletes it`() {
        store.save(run(), findings("delivery-1", 1))
        val later = DynamoReviewRunStore(table, Clock.fixed(T0.plus(Duration.ofDays(181)), ZoneOffset.UTC))

        later.runs(7, after = null, limit = 20).runs.shouldBeEmpty()
        later.run("delivery-1").shouldBeNull()
    }
}
