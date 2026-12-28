package io.github.yassineh04.firstpass.persistence

import io.github.yassineh04.firstpass.core.dashboard.ReviewHistoryStore
import io.github.yassineh04.firstpass.core.dashboard.RunCursor
import io.github.yassineh04.firstpass.core.dashboard.RunPage
import io.github.yassineh04.firstpass.core.finding.Category
import io.github.yassineh04.firstpass.core.finding.Feedback
import io.github.yassineh04.firstpass.core.finding.Finding
import io.github.yassineh04.firstpass.core.finding.Severity
import io.github.yassineh04.firstpass.core.review.ProviderUsage
import io.github.yassineh04.firstpass.core.store.FindingRecord
import io.github.yassineh04.firstpass.core.store.ReviewRunRecord
import io.github.yassineh04.firstpass.core.store.ReviewRunStore
import io.github.yassineh04.firstpass.core.store.RunStatus
import io.github.yassineh04.firstpass.core.webhook.ReviewTrigger
import software.amazon.awssdk.services.dynamodb.model.AttributeValue
import java.time.Clock
import java.time.Duration
import java.time.Instant

/**
 * Review runs (`REPO#{repoId}`, `RUN#{receivedAt}#{runId}`, also indexed by GSI1 under
 * `PR#{repoId}#{number}`), their findings (`RUN#{runId}`, `FINDING#{index}`) and a pointer from
 * the run id to the run (`RUN#{runId}`, `META`), kept 180 days.
 * A replayed job has the same keys and overwrites its run. A run past its expiry is never read,
 * even before DynamoDB's TTL deletes it.
 */
class DynamoReviewRunStore(
    private val table: FirstPassTable,
    private val clock: Clock,
) : ReviewRunStore,
    ReviewHistoryStore {
    /** Findings a previous attempt of the same job had beyond the new ones are deleted. */
    override fun save(
        run: ReviewRunRecord,
        findings: List<FindingRecord>,
    ) {
        val expiresAt = Values.expiry(run.receivedAt.plus(KEPT))
        val stale =
            table
                .query(Keys.run(run.runId), Keys.FINDING_PREFIX)
                .filter { it.string(Attr.SK) >= findingKey(findings.size) }
                .map { it.key() }
        val runItems = listOf(runItem(run, expiresAt), pointerItem(run, expiresAt))
        table.writeAll(items = runItems + findings.map { findingItem(it, expiresAt) }, deletions = stale)
    }

    /** Newest first, in pages; the cursor is the run where the last page stopped. */
    override fun runs(
        repoId: Long,
        after: RunCursor?,
        limit: Int,
    ): RunPage {
        val page =
            table.queryPageDescending(
                Keys.repository(repoId),
                Keys.RUN_PREFIX,
                limit,
                after?.let { runKey(it.receivedAt, it.runId) },
            )
        val now = clock.instant()
        return RunPage(page.items.filterNot { it.isExpired(now) }.map(::runOf), page.lastSortKey?.let(::cursorOf))
    }

    /** Two strongly consistent reads: the pointer, then the run itself. */
    override fun run(runId: String): ReviewRunRecord? {
        val pointer = table.get(Keys.of(Keys.run(runId), Keys.META)) ?: return null
        val run = table.get(Keys.of(Keys.repository(pointer.long("repoId")), pointer.string("runKey")))
        return run?.takeUnless { it.isExpired(clock.instant()) }?.let(::runOf)
    }

    /** The findings of the run [runId]. */
    override fun findings(runId: String): List<FindingRecord> =
        table.query(Keys.run(runId), Keys.FINDING_PREFIX).map(::findingOf)

    private fun runItem(
        run: ReviewRunRecord,
        expiresAt: AttributeValue,
    ): Item {
        val time = Keys.sortable(run.receivedAt)
        return Keys.of(Keys.repository(run.repoId), runKey(run.receivedAt, run.runId)) +
            mapOf(
                Attr.GSI1_PK to Values.s("${Keys.PR_PREFIX}${run.repoId}#${run.pullRequest}"),
                Attr.GSI1_SK to Values.s("${Keys.RUN_PREFIX}$time"),
                "runId" to Values.s(run.runId),
                "prNumber" to Values.n(run.pullRequest),
                "headSha" to Values.s(run.headSha),
                "trigger" to Values.s(run.trigger.name),
                "status" to Values.s(run.status.name),
                "receivedAt" to Values.time(run.receivedAt),
                "startedAt" to Values.time(run.startedAt),
                "durationMs" to Values.n(run.durationMs),
                "usage" to AttributeValue.fromL(run.usage.map(::usageOf)),
                "filesReviewed" to Values.n(run.filesReviewed),
                "filesSkipped" to Values.n(run.filesSkipped),
                "findingsPosted" to Values.n(run.findingsPosted),
                "findingsSummarized" to Values.n(run.findingsSummarized),
                Attr.EXPIRES_AT to expiresAt,
            )
    }

    /** Where the run of a run id is, so that the dashboard finds it from the id alone. */
    private fun pointerItem(
        run: ReviewRunRecord,
        expiresAt: AttributeValue,
    ): Item =
        Keys.of(Keys.run(run.runId), Keys.META) +
            mapOf(
                "repoId" to Values.n(run.repoId),
                "runKey" to Values.s(runKey(run.receivedAt, run.runId)),
                Attr.EXPIRES_AT to expiresAt,
            )

    private fun usageOf(usage: ProviderUsage): AttributeValue =
        AttributeValue.fromM(
            buildMap {
                put("provider", Values.s(usage.provider))
                usage.model?.let { put("model", Values.s(it)) }
                put("calls", Values.n(usage.calls))
                put("tokensIn", Values.n(usage.inputTokens))
                put("tokensOut", Values.n(usage.outputTokens))
            },
        )

    private fun findingItem(
        record: FindingRecord,
        expiresAt: AttributeValue,
    ): Item {
        val finding = record.finding
        return buildMap {
            putAll(Keys.of(Keys.run(record.runId), findingKey(record.index)))
            put("path", Values.s(finding.path))
            put("line", Values.n(finding.line))
            finding.startLine?.let { put("startLine", Values.n(it)) }
            put("severity", Values.s(finding.severity.name))
            put("category", Values.s(finding.category.name))
            put("title", Values.s(finding.title))
            put("body", Values.s(finding.body))
            finding.suggestion?.let { put("suggestion", Values.s(it)) }
            put("confidence", Values.n(finding.confidence))
            put("fingerprint", Values.s(finding.fingerprint))
            put("inline", Values.bool(record.inline))
            record.commentId?.let { put(COMMENT_ID, Values.n(it)) }
            record.commentUrl?.let { put("commentUrl", Values.s(it)) }
            put(FEEDBACK, feedbackValue(record.feedback))
            put(Attr.EXPIRES_AT, expiresAt)
        }
    }

    private companion object {
        val KEPT: Duration = Duration.ofDays(180)
    }
}

private const val INDEX_DIGITS = 3
private const val COMMENT_ID = "commentId"

/** The attribute of a finding's feedback, in lower case: `none`, `accepted` or `rejected`. */
internal const val FEEDBACK = "feedback"

internal fun feedbackValue(feedback: Feedback): AttributeValue = Values.s(feedback.name.lowercase())

/** The sort key of a finding in its run: three digits, so that the text order is the order of the findings. */
internal fun findingKey(index: Int) = Keys.FINDING_PREFIX + index.toString().padStart(INDEX_DIGITS, '0')

/** The sort key of a run in its repository: its reception time, then its id, which has no `#`. */
private fun runKey(
    receivedAt: Instant,
    runId: String,
) = "${Keys.RUN_PREFIX}${Keys.sortable(receivedAt)}#$runId"

private fun cursorOf(runKey: String): RunCursor {
    val timeAndId = runKey.removePrefix(Keys.RUN_PREFIX)
    return RunCursor(Instant.parse(timeAndId.substringBefore('#')), timeAndId.substringAfter('#'))
}

internal fun runOf(item: Item) =
    ReviewRunRecord(
        runId = item.string("runId"),
        repoId = item.string(Attr.PK).removePrefix(Keys.REPO_PREFIX).toLong(),
        pullRequest = item.int("prNumber"),
        headSha = item.string("headSha"),
        trigger = ReviewTrigger.valueOf(item.string("trigger")),
        status = RunStatus.valueOf(item.string("status")),
        receivedAt = item.instant("receivedAt"),
        startedAt = item.instant("startedAt"),
        durationMs = item.long("durationMs"),
        usage = item["usage"]?.l().orEmpty().map { usageFrom(it.m()) },
        filesReviewed = item.int("filesReviewed"),
        filesSkipped = item.int("filesSkipped"),
        findingsPosted = item.int("findingsPosted"),
        findingsSummarized = item.int("findingsSummarized"),
    )

private fun usageFrom(item: Item) =
    ProviderUsage(
        provider = item.string("provider"),
        model = item.stringOrNull("model"),
        calls = item.int("calls"),
        inputTokens = item.int("tokensIn"),
        outputTokens = item.int("tokensOut"),
    )

internal fun findingOf(item: Item) =
    FindingRecord(
        runId = item.string(Attr.PK).removePrefix(Keys.RUN_PREFIX),
        index = item.string(Attr.SK).removePrefix(Keys.FINDING_PREFIX).toInt(),
        finding =
            Finding(
                path = item.string("path"),
                startLine = item["startLine"]?.n()?.toInt(),
                line = item.int("line"),
                severity = Severity.valueOf(item.string("severity")),
                category = Category.valueOf(item.string("category")),
                title = item.string("title"),
                body = item.string("body"),
                suggestion = item.stringOrNull("suggestion"),
                confidence = item["confidence"]?.n()?.toDouble() ?: throw CorruptItemException("confidence"),
                fingerprint = item.string("fingerprint"),
            ),
        inline = item.flag("inline"),
        commentId = item[COMMENT_ID]?.n()?.toLong(),
        commentUrl = item.stringOrNull("commentUrl"),
        feedback = Feedback.valueOf(item.stringOrNull(FEEDBACK)?.uppercase() ?: Feedback.NONE.name),
    )
