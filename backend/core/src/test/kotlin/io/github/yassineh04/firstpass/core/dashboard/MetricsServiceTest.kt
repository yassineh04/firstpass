package io.github.yassineh04.firstpass.core.dashboard

import io.github.yassineh04.firstpass.core.auth.GitHubUser
import io.github.yassineh04.firstpass.core.auth.RepoPermission
import io.github.yassineh04.firstpass.core.auth.Session
import io.github.yassineh04.firstpass.core.finding.Category
import io.github.yassineh04.firstpass.core.finding.Severity
import io.github.yassineh04.firstpass.core.store.DailyMetrics
import io.github.yassineh04.firstpass.core.store.RepositoryRecord
import io.github.yassineh04.firstpass.core.webhook.RepositoryRef
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class MetricsServiceTest {
    /** Late on December 22 in Montreal, already December 23 in UTC. */
    private val now = Instant.parse("2026-12-23T04:30:00Z")
    private val clock = Clock.fixed(now, ZoneId.of("America/Montreal"))
    private val today = LocalDate.parse("2026-12-23")
    private val repositories = MemoryDashboardStore()
    private val reads = mutableListOf<Triple<Long, LocalDate, LocalDate>>()
    private val stored = mutableListOf<DailyMetrics>()
    private val service =
        MetricsService(
            repositories,
            { repoId, from, to ->
                reads += Triple(repoId, from, to)
                stored.filter { it.day in from..to }
            },
            clock,
        )

    private val app = RepositoryRef(7, "octo/app", private = false)
    private val hidden = RepositoryRef(10, "octo/hidden", private = false)
    private val elsewhere = RepositoryRef(11, "other/tool", private = false)

    /** octocat in installation 42 reads 7, sees nothing of 10; 11 is in installation 43. */
    private val session =
        Session(
            id = "session-1",
            user = GitHubUser(5, "octocat", null),
            installationIds = setOf(42),
            repoPermissions = mapOf(7L to RepoPermission.READ, 11L to RepoPermission.ADMIN),
            expiresAt = now.plusSeconds(3600),
        )

    init {
        listOf(app, hidden).forEach { repositories.add(RepositoryRecord(42, it, enabled = true, consentAt = null)) }
        repositories.add(RepositoryRecord(43, elsewhere, enabled = true, consentAt = null))
    }

    @Test
    fun `gives one entry per UTC day, oldest first, with zeros for the days without reviews`() {
        stored += DailyMetrics(today.minusDays(5), reviews = 2, durationMsTotal = 9_000, findingsPosted = 3)
        stored += DailyMetrics(today, reviews = 1, durationMsTotal = 4_000, findingsSummarized = 2, rejected = 1)

        val found = service.metrics(session, repoId = 7, days = 7).shouldBeInstanceOf<MetricsAnswer.Found>()

        found.repository shouldBe DashboardRepository(RepositoryRecord(42, app, true, null), RepoPermission.READ)
        val metrics = found.metrics
        metrics.from shouldBe LocalDate.parse("2026-12-17")
        metrics.to shouldBe today
        metrics.days.map { it.day } shouldBe (6L downTo 0L).map { today.minusDays(it) }
        metrics.days.map { it.reviews } shouldBe listOf(0, 2, 0, 0, 0, 0, 1)
        metrics.days.first() shouldBe DailyMetrics(LocalDate.parse("2026-12-17"))
        reads shouldBe listOf(Triple(7L, LocalDate.parse("2026-12-17"), today))
    }

    @Test
    fun `adds the days up, with every severity and category, in their usual order, even at zero`() {
        stored +=
            DailyMetrics(
                today.minusDays(1),
                reviews = 2,
                durationMsTotal = 9_000,
                findingsPosted = 3,
                findingsSummarized = 1,
                accepted = 2,
                bySeverity = mapOf(Severity.MAJOR to 3, Severity.NIT to 1),
                byCategory = mapOf(Category.BUG to 4),
            )
        stored +=
            DailyMetrics(
                today,
                reviews = 1,
                durationMsTotal = 1_000,
                findingsPosted = 1,
                rejected = 1,
                bySeverity = mapOf(Severity.MAJOR to 1),
                byCategory = mapOf(Category.SECURITY to 1),
            )

        val totals =
            service
                .metrics(session, repoId = 7, days = 30)
                .shouldBeInstanceOf<MetricsAnswer.Found>()
                .metrics.totals

        totals shouldBe
            MetricsTotals(
                reviews = 3,
                durationMsTotal = 10_000,
                findingsPosted = 4,
                findingsSummarized = 1,
                accepted = 2,
                rejected = 1,
                bySeverity = mapOf(Severity.CRITICAL to 0, Severity.MAJOR to 4, Severity.MINOR to 0, Severity.NIT to 1),
                byCategory = Category.entries.associateWith { 0 } + mapOf(Category.BUG to 4, Category.SECURITY to 1),
            )
        totals.bySeverity.keys.toList() shouldBe Severity.entries
        totals.byCategory.keys.toList() shouldBe Category.entries
    }

    @Test
    fun `reads from 1 to 120 days, the time the counters are kept, and refuses any other number`() {
        val oneDay = service.metrics(session, 7, days = 1).shouldBeInstanceOf<MetricsAnswer.Found>()
        val longest = service.metrics(session, 7, days = 120).shouldBeInstanceOf<MetricsAnswer.Found>()

        oneDay.metrics.from shouldBe today
        longest.metrics.days.size shouldBe 120

        listOf(0, -1, 121).forEach { service.metrics(session, 7, days = it) shouldBe MetricsAnswer.InvalidDays }
        reads.size shouldBe 2
    }

    @Test
    fun `hides a repository the user cannot see, from another installation or unknown, whatever the days`() {
        listOf(10L, 11L, 99L).forEach {
            service.metrics(session, it, days = 30) shouldBe MetricsAnswer.NotFound
            service.metrics(session, it, days = 0) shouldBe MetricsAnswer.NotFound
        }

        reads.shouldBeEmpty()
    }
}
