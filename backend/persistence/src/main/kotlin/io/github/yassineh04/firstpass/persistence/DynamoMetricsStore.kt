package io.github.yassineh04.firstpass.persistence

import io.github.yassineh04.firstpass.core.dashboard.MetricsReader
import io.github.yassineh04.firstpass.core.finding.Category
import io.github.yassineh04.firstpass.core.finding.Severity
import io.github.yassineh04.firstpass.core.store.DailyMetrics
import io.github.yassineh04.firstpass.core.store.MetricsStore
import io.github.yassineh04.firstpass.core.store.ReviewMetrics
import software.amazon.awssdk.services.dynamodb.model.AttributeValue
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * The daily counters of each repository: one item per repository and UTC day,
 * `METRICS#{repoId}` under `DAY#{yyyy-mm-dd}`, kept 120 days. Severities and categories are maps
 * keyed by their names.
 *
 * DynamoDB cannot update a key of a map that does not exist yet, so a review takes two UpdateItem
 * calls. The first creates the empty maps and the expiry when they are missing: running it twice
 * changes nothing. The second adds every counter of the review at once, atomically, so that two jobs
 * adding to the same day never lose a review.
 */
class DynamoMetricsStore(
    private val table: FirstPassTable,
    private val clock: Clock,
) : MetricsStore,
    MetricsReader {
    override fun addReview(
        repoId: Long,
        day: String,
        review: ReviewMetrics,
    ) {
        val key = Keys.of(Keys.metrics(repoId), dayKey(day))
        table.client.updateItem {
            it
                .tableName(table.name)
                .key(key)
                .updateExpression(
                    "SET #severity = if_not_exists(#severity, :empty), #category = if_not_exists(#category, :empty), " +
                        "#expiresAt = if_not_exists(#expiresAt, :expiresAt)",
                ).expressionAttributeNames(
                    mapOf("#severity" to BY_SEVERITY, "#category" to BY_CATEGORY, "#expiresAt" to Attr.EXPIRES_AT),
                ).expressionAttributeValues(
                    mapOf(":empty" to AttributeValue.fromM(emptyMap()), ":expiresAt" to expiry(day)),
                )
        }
        val addition = Addition()
        addition.add(REVIEWS, 1)
        addition.add(DURATION, review.durationMs)
        addition.add(POSTED, review.findingsPosted)
        addition.add(SUMMARIZED, review.findingsSummarized)
        review.bySeverity.forEach { (severity, count) -> addition.add(BY_SEVERITY, severity.name, count) }
        review.byCategory.forEach { (category, count) -> addition.add(BY_CATEGORY, category.name, count) }
        table.client.updateItem {
            it
                .tableName(table.name)
                .key(key)
                .updateExpression(addition.expression())
                .expressionAttributeNames(addition.names)
                .expressionAttributeValues(addition.values)
        }
    }

    /**
     * One UpdateItem: the two counters are numbers at the top of the item, which ADD creates when
     * they are missing. A day that feedback alone creates gets the expiry of that day, so a review
     * day already past its 120 days is never kept longer.
     */
    override fun addFeedback(
        repoId: Long,
        day: String,
        accepted: Int,
        rejected: Int,
    ) {
        table.client.updateItem {
            it
                .tableName(table.name)
                .key(Keys.of(Keys.metrics(repoId), dayKey(day)))
                .updateExpression(
                    "SET #expiresAt = if_not_exists(#expiresAt, :expiresAt) " +
                        "ADD #accepted :accepted, #rejected :rejected",
                ).expressionAttributeNames(
                    mapOf("#expiresAt" to Attr.EXPIRES_AT, "#accepted" to ACCEPTED, "#rejected" to REJECTED),
                ).expressionAttributeValues(
                    mapOf(
                        ":expiresAt" to expiry(day),
                        ":accepted" to Values.n(accepted),
                        ":rejected" to Values.n(rejected),
                    ),
                )
        }
    }

    override fun days(
        repoId: Long,
        from: LocalDate,
        to: LocalDate,
    ): List<DailyMetrics> {
        val now = clock.instant()
        return table
            .queryBetween(Keys.metrics(repoId), dayKey(from.toString()), dayKey(to.toString()))
            .filterNot { it.isExpired(now) }
            .map(::dailyOf)
    }

    /** One ADD action and the names and values it uses: DynamoDB refuses any name or value left unused. */
    private class Addition {
        val names = mutableMapOf<String, String>()
        val values = mutableMapOf<String, AttributeValue>()
        private val actions = mutableListOf<String>()

        fun add(
            attribute: String,
            amount: Number,
        ) {
            val path = name(attribute)
            actions += "$path ${value(amount)}"
        }

        /** Adds [amount] to the [key] of the map [attribute]. */
        fun add(
            attribute: String,
            key: String,
            amount: Number,
        ) {
            val path = "${name(attribute)}.${name(key)}"
            actions += "$path ${value(amount)}"
        }

        fun expression() = "ADD " + actions.joinToString(", ")

        private fun name(name: String): String {
            val placeholder = names.entries.firstOrNull { it.value == name }?.key ?: "#n${names.size}"
            names[placeholder] = name
            return placeholder
        }

        private fun value(amount: Number): String {
            val placeholder = ":v${values.size}"
            values[placeholder] = Values.n(amount)
            return placeholder
        }
    }

    private companion object {
        const val DAY_PREFIX = "DAY#"
        const val REVIEWS = "reviews"
        const val DURATION = "durationMsTotal"
        const val POSTED = "findingsPosted"
        const val SUMMARIZED = "findingsSummarized"
        const val ACCEPTED = "accepted"
        const val REJECTED = "rejected"
        const val BY_SEVERITY = "bySeverity"
        const val BY_CATEGORY = "byCategory"
        const val KEPT_DAYS = 120L

        fun dayKey(day: String) = "$DAY_PREFIX$day"

        fun expiry(day: String) =
            Values.n(
                LocalDate
                    .parse(day)
                    .plusDays(KEPT_DAYS)
                    .atStartOfDay()
                    .toEpochSecond(ZoneOffset.UTC),
            )

        fun dailyOf(item: Item) =
            DailyMetrics(
                day = LocalDate.parse(item.string(Attr.SK).removePrefix(DAY_PREFIX)),
                reviews = item.counter(REVIEWS),
                durationMsTotal = item[DURATION]?.n()?.toLong() ?: 0,
                findingsPosted = item.counter(POSTED),
                findingsSummarized = item.counter(SUMMARIZED),
                accepted = item.counter(ACCEPTED),
                rejected = item.counter(REJECTED),
                bySeverity = item.counts(BY_SEVERITY, Severity.entries),
                byCategory = item.counts(BY_CATEGORY, Category.entries),
            )

        /** The counts of the map [name] for the [known] entries; a name this version does not know is skipped. */
        fun <T : Enum<T>> Item.counts(
            name: String,
            known: List<T>,
        ): Map<T, Int> {
            val stored = this[name]?.takeIf { it.hasM() }?.m().orEmpty()
            return known.mapNotNull { entry -> stored[entry.name]?.n()?.toInt()?.let { entry to it } }.toMap()
        }
    }
}
