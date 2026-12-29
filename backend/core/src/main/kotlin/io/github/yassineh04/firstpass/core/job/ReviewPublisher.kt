package io.github.yassineh04.firstpass.core.job

import io.github.yassineh04.firstpass.core.github.GitHubPort
import io.github.yassineh04.firstpass.core.github.InlineComment
import io.github.yassineh04.firstpass.core.github.PostedComment
import io.github.yassineh04.firstpass.core.github.ReviewSubmission
import io.github.yassineh04.firstpass.core.publish.CommentFormatter
import io.github.yassineh04.firstpass.core.publish.SummaryFormatter
import io.github.yassineh04.firstpass.core.publish.SummaryInput
import io.github.yassineh04.firstpass.core.review.ReviewReport
import java.time.Clock
import java.time.Duration
import kotlin.time.toKotlinDuration

/**
 * What was published: the report as posted (the inline comments may have moved to the summary),
 * the body of the review, and whether GitHub accepted it. [comments] has the GitHub comment of each
 * inline finding of the report, in order, or null when it is not known.
 */
internal class Published(
    val report: ReviewReport,
    val body: String,
    val accepted: Boolean,
    val comments: List<PostedComment?> = emptyList(),
)

/** One COMMENT review on the reviewed head, with the summary and the inline comments (ADR 0007). */
internal class ReviewPublisher(
    private val github: GitHubPort,
    private val clock: Clock,
    private val transparencyUrl: String,
) {
    /** GitHub refuses the whole review when one inline comment is invalid (HTTP 422): they all move to the summary. */
    fun publish(
        context: ReviewContext,
        scope: ReviewScope,
        report: ReviewReport,
    ): Published {
        val first = submission(context, scope, report)
        val reviewId = send(context, first)
        if (reviewId != null) return Published(report, first.body, accepted = true, posted(context, reviewId, first))
        val moved = report.copy(inline = emptyList(), summary = report.inline + report.summary)
        val second = submission(context, scope, moved)
        return Published(moved, second.body, accepted = send(context, second) != null)
    }

    private fun send(
        context: ReviewContext,
        submission: ReviewSubmission,
    ): Long? =
        github.publishReview(context.job.installationId, context.job.repository, context.job.pullRequest, submission)

    /**
     * The GitHub comment of each inline comment of the review, to link it and to read its feedback
     * when the pull request closes. Only a nicety: when GitHub cannot list them, the review stays
     * published and its comments get no link, rather than the job failing and publishing it twice.
     */
    private fun posted(
        context: ReviewContext,
        reviewId: Long,
        submission: ReviewSubmission,
    ): List<PostedComment?> {
        if (submission.comments.isEmpty()) return emptyList()
        val job = context.job
        val listed =
            runCatching { github.reviewComments(job.installationId, job.repository, job.pullRequest, reviewId) }
                .getOrDefault(emptyList())
        return CommentMatcher.match(submission.comments, listed)
    }

    private fun submission(
        context: ReviewContext,
        scope: ReviewScope,
        report: ReviewReport,
    ): ReviewSubmission {
        val language = context.settings.language
        val model =
            report.usage
                .mapNotNull { it.model }
                .distinct()
                .joinToString(", ")
                .ifEmpty { "FirstPass" }
        val duration = Duration.between(context.startedAt, clock.instant()).toKotlinDuration()
        val summary =
            SummaryInput(
                report,
                scope.files.size,
                context.settings.maxComments,
                context.configIssues,
                duration,
                language,
                transparencyUrl,
                scope.since,
            )
        val comments =
            report.inline.map {
                InlineComment(
                    it.path,
                    it.line,
                    it.startLine,
                    CommentFormatter.inline(it, model, language, transparencyUrl),
                )
            }
        return ReviewSubmission(context.job.headSha, SummaryFormatter.summary(summary), comments)
    }
}
