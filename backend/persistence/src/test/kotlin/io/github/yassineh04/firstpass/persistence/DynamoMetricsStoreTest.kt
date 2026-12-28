package io.github.yassineh04.firstpass.persistence

import io.github.yassineh04.firstpass.core.finding.Category
import io.github.yassineh04.firstpass.core.finding.Severity
import io.github.yassineh04.firstpass.core.store.DailyMetrics
import io.github.yassineh04.firstpass.core.store.ReviewMetrics
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.concurrent.Callable
import java.util.concurrent.Executors

class DynamoMetricsStoreTest {
    private val table = DynamoLocal.freshTable()
    private val store = DynamoMetricsStore(table, Clock.fixed(T0, ZoneOffset.UTC))
    private val day = LocalDate.parse("2026-11-09")
    private val oneBug = ReviewMetrics(1_000, 1, 0, mapOf(Severity.MAJOR to 1), mapOf(Category.BUG to 1))

    @Test
    fun `adds each review to the counters of its day, with its findings by severity and by category`() {
        store.addReview(
            7,
            "2026-11-09",
            ReviewMetrics(
                durationMs = 4_000,
                findingsPosted = 2,
                findingsSummarized = 1,
                bySeverity = mapOf(Severity.MAJOR to 2, Severity.NIT to 1),
                byCategory = mapOf(Category.BUG to 2, Category.SECURITY to 1),
            ),
        )
        store.addReview(7, "2026-11-09", ReviewMetrics(500, 0, 0, emptyMap(), emptyMap()))
        store.addReview(
            7,
            "2026-11-09",
            ReviewMetrics(1_000, 1, 0, mapOf(Severity.MAJOR to 1), mapOf(Category.TESTS to 1)),
        )

        store.days(7, day, day) shouldBe
            listOf(
                DailyMetrics(
                    day,
                    reviews = 3,
                    durationMsTotal = 5_500,
                    findingsPosted = 3,
                    findingsSummarized = 1,
                    bySeverity = mapOf(Severity.MAJOR to 3, Severity.NIT to 1),
                    byCategory = mapOf(Category.BUG to 2, Category.SECURITY to 1, Category.TESTS to 1),
                ),
            )
    }

    @Test
    fun `reads the days of one repository between two dates, both included, oldest first`() {
        listOf("2026-11-06", "2026-11-01", "2026-11-05", "2026-11-02").forEach { store.addReview(7, it, oneBug) }
        store.addReview(9, "2026-11-03", oneBug)

        store.days(7, LocalDate.parse("2026-11-02"), LocalDate.parse("2026-11-05")).map { it.day.toString() } shouldBe
            listOf("2026-11-02", "2026-11-05")
        store.days(9, LocalDate.parse("2026-11-04"), LocalDate.parse("2026-11-09")).shouldBeEmpty()
    }

    @Test
    fun `keeps each day 120 days and never returns one past that`() {
        store.addReview(7, "2026-11-09", oneBug)
        val expiry = day.plusDays(120).atStartOfDay().toEpochSecond(ZoneOffset.UTC)

        table.items("METRICS#7").single().long("expiresAt") shouldBe expiry
        DynamoMetricsStore(table, Clock.fixed(Instant.ofEpochSecond(expiry), ZoneOffset.UTC))
            .days(7, day, day)
            .single()
            .reviews shouldBe 1
        DynamoMetricsStore(table, Clock.fixed(Instant.ofEpochSecond(expiry + 1), ZoneOffset.UTC))
            .days(7, day, day)
            .shouldBeEmpty()
    }

    @Test
    fun `adds the feedback of comments to the day of their review, and takes back a feedback that changed`() {
        store.addReview(7, "2026-11-09", oneBug)

        store.addFeedback(7, "2026-11-09", accepted = 2, rejected = 1)
        store.addFeedback(7, "2026-11-09", accepted = -1, rejected = 1)

        val counted = store.days(7, day, day).single()
        counted.reviews shouldBe 1
        counted.accepted shouldBe 1
        counted.rejected shouldBe 2
    }

    @Test
    fun `gives a day that only feedback created the expiry of that day`() {
        store.addFeedback(7, "2026-11-09", accepted = 1, rejected = 0)

        table.items("METRICS#7").single().long("expiresAt") shouldBe
            day.plusDays(120).atStartOfDay().toEpochSecond(ZoneOffset.UTC)
        store.days(7, day, day) shouldBe listOf(DailyMetrics(day, accepted = 1))
    }

    @Test
    fun `loses no review when several jobs add to the same new day at once`() {
        val pool = Executors.newFixedThreadPool(8)
        try {
            pool.invokeAll(List(20) { Callable { store.addReview(7, "2026-11-09", oneBug) } }).forEach { it.get() }
        } finally {
            pool.shutdown()
        }

        val counted = store.days(7, day, day).single()
        counted.reviews shouldBe 20
        counted.durationMsTotal shouldBe 20_000
        counted.bySeverity shouldBe mapOf(Severity.MAJOR to 20)
        counted.byCategory shouldBe mapOf(Category.BUG to 20)
    }

    @Test
    fun `skips a severity or category this version of FirstPass does not know`() {
        store.addReview(7, "2026-11-09", oneBug)
        table.client.updateItem {
            it
                .tableName(table.name)
                .key(Keys.of("METRICS#7", "DAY#2026-11-09"))
                .updateExpression("SET bySeverity.#gone = :n, byCategory.#gone = :n")
                .expressionAttributeNames(mapOf("#gone" to "STYLE"))
                .expressionAttributeValues(mapOf(":n" to Values.n(4)))
        }

        val read = store.days(7, day, day).single()
        read.bySeverity shouldBe mapOf(Severity.MAJOR to 1)
        read.byCategory shouldBe mapOf(Category.BUG to 1)
    }
}
