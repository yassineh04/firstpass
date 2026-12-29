package io.github.yassineh04.firstpass.persistence

import io.github.yassineh04.firstpass.core.finding.Feedback
import io.github.yassineh04.firstpass.core.store.CommentedFinding
import io.github.yassineh04.firstpass.core.store.FeedbackStore
import software.amazon.awssdk.services.dynamodb.model.ConditionalCheckFailedException
import java.time.Clock

/**
 * The feedback of the findings that DynamoReviewRunStore saves. The reviews of a pull request come
 * from GSI1 (`PR#{repoId}#{number}`), then the findings of each review that published inline
 * comments: one query for the index and one per such review.
 */
class DynamoFeedbackStore(
    private val table: FirstPassTable,
    private val clock: Clock,
) : FeedbackStore {
    override fun commentedFindings(
        repoId: Long,
        number: Int,
    ): List<CommentedFinding> {
        val now = clock.instant()
        return table
            .queryGsi1Prefix("${Keys.PR_PREFIX}$repoId#$number", Keys.RUN_PREFIX)
            .filterNot { it.isExpired(now) }
            .map(::runOf)
            .filter { it.findingsPosted > 0 }
            .flatMap { run ->
                table.query(Keys.run(run.runId), Keys.FINDING_PREFIX).map(::findingOf).mapNotNull { record ->
                    record.commentId?.let { CommentedFinding(run.runId, record.index, it, run.day, record.feedback) }
                }
            }
    }

    /** One conditional UpdateItem: a finding that is missing, or whose feedback changed since, is left as it is. */
    override fun recordFeedback(
        runId: String,
        index: Int,
        from: Feedback,
        to: Feedback,
    ): Boolean =
        try {
            table.client.updateItem {
                it
                    .tableName(table.name)
                    .key(Keys.of(Keys.run(runId), findingKey(index)))
                    .updateExpression("SET #feedback = :to")
                    .conditionExpression("#feedback = :from")
                    .expressionAttributeNames(mapOf("#feedback" to FEEDBACK))
                    .expressionAttributeValues(mapOf(":from" to feedbackValue(from), ":to" to feedbackValue(to)))
            }
            true
        } catch (_: ConditionalCheckFailedException) {
            false
        }
}

/** The items of GSI1 under [gsi1pk] whose sort key starts with [prefix]; eventually consistent, like any GSI read. */
private fun FirstPassTable.queryGsi1Prefix(
    gsi1pk: String,
    prefix: String,
): List<Item> =
    client
        .queryPaginator {
            it
                .tableName(name)
                .indexName(FirstPassTable.GSI1)
                .keyConditionExpression("#gsi1pk = :gsi1pk AND begins_with(#gsi1sk, :prefix)")
                .expressionAttributeNames(mapOf("#gsi1pk" to Attr.GSI1_PK, "#gsi1sk" to Attr.GSI1_SK))
                .expressionAttributeValues(mapOf(":gsi1pk" to Values.s(gsi1pk), ":prefix" to Values.s(prefix)))
        }.items()
        .toList()
