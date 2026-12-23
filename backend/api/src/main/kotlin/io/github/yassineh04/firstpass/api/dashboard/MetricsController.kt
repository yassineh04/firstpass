package io.github.yassineh04.firstpass.api.dashboard

import io.github.yassineh04.firstpass.api.ApiProblem
import io.github.yassineh04.firstpass.api.ProblemCodes
import io.github.yassineh04.firstpass.core.auth.Session
import io.github.yassineh04.firstpass.core.dashboard.MetricsAnswer
import io.github.yassineh04.firstpass.core.dashboard.MetricsService
import io.github.yassineh04.firstpass.core.dashboard.MetricsTotals
import io.github.yassineh04.firstpass.core.finding.Category
import io.github.yassineh04.firstpass.core.finding.Severity
import io.github.yassineh04.firstpass.core.store.DailyMetrics
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.time.LocalDate

/**
 * The counters of one UTC day. [findingsPosted] counts the inline comments, the ones people can
 * react to; [accepted] and [rejected] count the reactions to them.
 */
data class MetricsDayView(
    val day: LocalDate,
    val reviews: Int,
    val durationMsTotal: Long,
    val findingsPosted: Int,
    val findingsSummarized: Int,
    val accepted: Int,
    val rejected: Int,
) {
    companion object {
        fun of(day: DailyMetrics) =
            MetricsDayView(
                day = day.day,
                reviews = day.reviews,
                durationMsTotal = day.durationMsTotal,
                findingsPosted = day.findingsPosted,
                findingsSummarized = day.findingsSummarized,
                accepted = day.accepted,
                rejected = day.rejected,
            )
    }
}

/** The published findings of one severity. */
data class SeverityCountView(
    val severity: Severity,
    val count: Int,
)

/** The published findings of one category. */
data class CategoryCountView(
    val category: Category,
    val count: Int,
)

/** The counters of the period added up; every severity and category is listed, in its usual order. */
data class MetricsTotalsView(
    val reviews: Int,
    val durationMsTotal: Long,
    val findingsPosted: Int,
    val findingsSummarized: Int,
    val accepted: Int,
    val rejected: Int,
    val bySeverity: List<SeverityCountView>,
    val byCategory: List<CategoryCountView>,
) {
    companion object {
        fun of(totals: MetricsTotals) =
            MetricsTotalsView(
                reviews = totals.reviews,
                durationMsTotal = totals.durationMsTotal,
                findingsPosted = totals.findingsPosted,
                findingsSummarized = totals.findingsSummarized,
                accepted = totals.accepted,
                rejected = totals.rejected,
                bySeverity = totals.bySeverity.map { (severity, count) -> SeverityCountView(severity, count) },
                byCategory = totals.byCategory.map { (category, count) -> CategoryCountView(category, count) },
            )
    }
}

/** The counters of a repository from [from] to [to], UTC days: one entry per day, oldest first. */
data class RepositoryMetricsView(
    val repository: RepositoryView,
    val from: LocalDate,
    val to: LocalDate,
    val days: List<MetricsDayView>,
    val totals: MetricsTotalsView,
)

/**
 * The metrics of the dashboard: anyone who sees a repository sees its daily counters, kept 120 days.
 * A review counts when FirstPass published it, or found nothing new on a later push.
 */
@RestController
@RequestMapping("/api/v1")
class MetricsController(
    private val metrics: MetricsService,
) {
    /** The last [days] UTC days, today included: from 1 to 120, 30 by default. */
    @GetMapping("/repos/{repoId}/metrics")
    fun metrics(
        @AuthenticationPrincipal session: Session,
        @PathVariable repoId: Long,
        @RequestParam(defaultValue = "30") days: Int,
    ): RepositoryMetricsView =
        when (val answer = metrics.metrics(session, repoId, days)) {
            is MetricsAnswer.Found -> {
                val found = answer.metrics
                RepositoryMetricsView(
                    repository = RepositoryView.of(answer.repository),
                    from = found.from,
                    to = found.to,
                    days = found.days.map(MetricsDayView::of),
                    totals = MetricsTotalsView.of(found.totals),
                )
            }

            MetricsAnswer.NotFound -> {
                throw ApiProblem(HttpStatus.NOT_FOUND, ProblemCodes.NOT_FOUND, "None of your repositories has this id.")
            }

            MetricsAnswer.InvalidDays -> {
                throw ApiProblem(
                    HttpStatus.BAD_REQUEST,
                    ProblemCodes.INVALID_DAYS,
                    "Ask for 1 to ${MetricsService.MAX_DAYS} days.",
                )
            }
        }
}
