package io.github.yassineh04.firstpass.api.dashboard

import io.github.yassineh04.firstpass.api.ApiProblem
import io.github.yassineh04.firstpass.api.ProblemCodes
import io.github.yassineh04.firstpass.core.auth.Session
import io.github.yassineh04.firstpass.core.dashboard.HistoryPage
import io.github.yassineh04.firstpass.core.dashboard.LinkedFinding
import io.github.yassineh04.firstpass.core.dashboard.LinkedRun
import io.github.yassineh04.firstpass.core.dashboard.ReviewDetail
import io.github.yassineh04.firstpass.core.dashboard.ReviewHistoryService
import io.github.yassineh04.firstpass.core.finding.Category
import io.github.yassineh04.firstpass.core.finding.Feedback
import io.github.yassineh04.firstpass.core.finding.Severity
import io.github.yassineh04.firstpass.core.review.ProviderUsage
import io.github.yassineh04.firstpass.core.store.RunStatus
import io.github.yassineh04.firstpass.core.webhook.ReviewTrigger
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.time.Instant

/** The calls and tokens of one model provider during a review. */
data class ProviderUsageView(
    val provider: String,
    val model: String?,
    val calls: Int,
    val tokensIn: Int,
    val tokensOut: Int,
) {
    companion object {
        fun of(usage: ProviderUsage) =
            ProviderUsageView(usage.provider, usage.model, usage.calls, usage.inputTokens, usage.outputTokens)
    }
}

/** One review of the history, with the link to its pull request on GitHub. */
data class ReviewView(
    val runId: String,
    val pullRequest: Int,
    val pullRequestUrl: String,
    val headSha: String,
    val trigger: ReviewTrigger,
    val status: RunStatus,
    val receivedAt: Instant,
    val startedAt: Instant,
    val durationMs: Long,
    val filesReviewed: Int,
    val filesSkipped: Int,
    val findingsPosted: Int,
    val findingsSummarized: Int,
    val providers: List<ProviderUsageView>,
) {
    companion object {
        fun of(linked: LinkedRun): ReviewView {
            val run = linked.run
            return ReviewView(
                runId = run.runId,
                pullRequest = run.pullRequest,
                pullRequestUrl = linked.pullRequestUrl,
                headSha = run.headSha,
                trigger = run.trigger,
                status = run.status,
                receivedAt = run.receivedAt,
                startedAt = run.startedAt,
                durationMs = run.durationMs,
                filesReviewed = run.filesReviewed,
                filesSkipped = run.filesSkipped,
                findingsPosted = run.findingsPosted,
                findingsSummarized = run.findingsSummarized,
                providers = run.usage.map(ProviderUsageView::of),
            )
        }
    }
}

/** A page of the history, newest first; [next] is the cursor of the next page, null on the last one. */
data class ReviewPageView(
    val repository: RepositoryView,
    val reviews: List<ReviewView>,
    val next: String?,
)

/**
 * One finding of a review: inline on the pull request, or in the summary only. A finding posted on a
 * line has [commentUrl] once it was linked to its comment, and [feedback] once the pull request
 * closed and people reacted to that comment or resolved its thread.
 */
data class FindingView(
    val index: Int,
    val path: String,
    val startLine: Int?,
    val line: Int,
    val severity: Severity,
    val category: Category,
    val title: String,
    val body: String,
    val suggestion: String?,
    val confidence: Double,
    val inline: Boolean,
    val url: String,
    val commentUrl: String?,
    val feedback: Feedback,
) {
    companion object {
        fun of(linked: LinkedFinding): FindingView {
            val finding = linked.record.finding
            return FindingView(
                index = linked.record.index,
                path = finding.path,
                startLine = finding.startLine,
                line = finding.line,
                severity = finding.severity,
                category = finding.category,
                title = finding.title,
                body = finding.body,
                suggestion = finding.suggestion,
                confidence = finding.confidence,
                inline = linked.record.inline,
                url = linked.url,
                commentUrl = linked.commentUrl,
                feedback = linked.record.feedback,
            )
        }
    }
}

/** The detail page of a review. */
data class ReviewDetailView(
    val repository: RepositoryView,
    val review: ReviewView,
    val findings: List<FindingView>,
) {
    companion object {
        fun of(detail: ReviewDetail) =
            ReviewDetailView(
                repository = RepositoryView.of(detail.repository),
                review = ReviewView.of(detail.run),
                findings = detail.findings.map(FindingView::of),
            )
    }
}

/**
 * The review history of the dashboard: anyone who sees a repository sees its
 * reviews and their findings. Reviews are kept 180 days.
 */
@RestController
@RequestMapping("/api/v1")
class ReviewsController(
    private val reviews: ReviewHistoryService,
) {
    /** Twenty reviews, newest first; send `next` back as `cursor` for the following page. */
    @GetMapping("/repos/{repoId}/reviews")
    fun history(
        @AuthenticationPrincipal session: Session,
        @PathVariable repoId: Long,
        @RequestParam(required = false) cursor: String?,
    ): ReviewPageView =
        when (val page = reviews.page(session, repoId, cursor)) {
            is HistoryPage.Found -> pageOf(page)
            HistoryPage.NotFound -> throw notFound("repositories")
            HistoryPage.InvalidCursor -> throw invalidCursor()
        }

    @GetMapping("/reviews/{runId}")
    fun detail(
        @AuthenticationPrincipal session: Session,
        @PathVariable runId: String,
    ): ReviewDetailView = reviews.detail(session, runId)?.let(ReviewDetailView::of) ?: throw notFound("reviews")

    private companion object {
        fun pageOf(page: HistoryPage.Found) =
            ReviewPageView(RepositoryView.of(page.repository), page.runs.map(ReviewView::of), page.next)

        fun notFound(what: String) =
            ApiProblem(HttpStatus.NOT_FOUND, ProblemCodes.NOT_FOUND, "None of your $what has this id.")

        fun invalidCursor() =
            ApiProblem(
                HttpStatus.BAD_REQUEST,
                ProblemCodes.INVALID_CURSOR,
                "This cursor was not given by the API; start again from the first page.",
            )
    }
}
