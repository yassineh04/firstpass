package io.github.yassineh04.firstpass.core.dashboard

import io.github.yassineh04.firstpass.core.auth.Session
import io.github.yassineh04.firstpass.core.finding.Category
import io.github.yassineh04.firstpass.core.finding.Severity
import io.github.yassineh04.firstpass.core.store.DailyMetrics
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneOffset

/** The daily counters the dashboard reads. */
fun interface MetricsReader {
    /** The counters of [repoId] from [from] to [to], both included; a day without reviews has none. */
    fun days(
        repoId: Long,
        from: LocalDate,
        to: LocalDate,
    ): List<DailyMetrics>
}

/** The counters of a period added up, with every severity and category in their usual order, even at zero. */
data class MetricsTotals(
    val reviews: Int,
    val durationMsTotal: Long,
    val findingsPosted: Int,
    val findingsSummarized: Int,
    val accepted: Int,
    val rejected: Int,
    val bySeverity: Map<Severity, Int>,
    val byCategory: Map<Category, Int>,
)

/** The counters of a repository from [from] to [to]: one entry per UTC day, oldest first, and their totals. */
data class RepositoryMetrics(
    val from: LocalDate,
    val to: LocalDate,
    val days: List<DailyMetrics>,
    val totals: MetricsTotals,
)

/** The outcome of a metrics request from the dashboard. */
sealed interface MetricsAnswer {
    data class Found(
        val repository: DashboardRepository,
        val metrics: RepositoryMetrics,
    ) : MetricsAnswer

    /** The user cannot see the repository, or FirstPass does not know it: the answer hides which. */
    data object NotFound : MetricsAnswer

    /** The number of days is outside 1 to [MetricsService.MAX_DAYS]. */
    data object InvalidDays : MetricsAnswer
}

/**
 * The metrics of the dashboard: anyone who sees a repository sees its daily counters for the last
 * days, today included. Days are UTC days, like the quotas.
 */
class MetricsService(
    store: DashboardStore,
    private val metrics: MetricsReader,
    private val clock: Clock,
) {
    private val access = RepositoryAccess(store)

    fun metrics(
        session: Session,
        repoId: Long,
        days: Int,
    ): MetricsAnswer {
        val repository = access.find(session, repoId)
        return when {
            repository == null -> MetricsAnswer.NotFound
            days !in 1..MAX_DAYS -> MetricsAnswer.InvalidDays
            else -> MetricsAnswer.Found(repository, read(repoId, days))
        }
    }

    private fun read(
        repoId: Long,
        days: Int,
    ): RepositoryMetrics {
        val to = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC)
        val from = to.minusDays(days - 1L)
        val stored = metrics.days(repoId, from, to).associateBy { it.day }
        val series = from.datesUntil(to.plusDays(1)).map { stored[it] ?: DailyMetrics(it) }.toList()
        return RepositoryMetrics(from, to, series, totals(series))
    }

    private fun totals(days: List<DailyMetrics>) =
        MetricsTotals(
            reviews = days.sumOf { it.reviews },
            durationMsTotal = days.sumOf { it.durationMsTotal },
            findingsPosted = days.sumOf { it.findingsPosted },
            findingsSummarized = days.sumOf { it.findingsSummarized },
            accepted = days.sumOf { it.accepted },
            rejected = days.sumOf { it.rejected },
            bySeverity = Severity.entries.associateWith { severity -> days.sumOf { it.bySeverity[severity] ?: 0 } },
            byCategory = Category.entries.associateWith { category -> days.sumOf { it.byCategory[category] ?: 0 } },
        )

    companion object {
        /** The daily counters are kept 120 days. */
        const val MAX_DAYS = 120
    }
}
