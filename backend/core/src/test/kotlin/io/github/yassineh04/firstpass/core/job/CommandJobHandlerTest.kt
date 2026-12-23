package io.github.yassineh04.firstpass.core.job

import io.github.yassineh04.firstpass.core.batch.ProviderBudget
import io.github.yassineh04.firstpass.core.diff.DiffFile
import io.github.yassineh04.firstpass.core.diff.FileStatus
import io.github.yassineh04.firstpass.core.finding.ModelReview
import io.github.yassineh04.firstpass.core.quota.QuotaLimits
import io.github.yassineh04.firstpass.core.quota.QuotaPolicy
import io.github.yassineh04.firstpass.core.review.LlmPort
import io.github.yassineh04.firstpass.core.review.LlmResult
import io.github.yassineh04.firstpass.core.review.ReviewProvider
import io.github.yassineh04.firstpass.core.settings.ReviewLanguage
import io.github.yassineh04.firstpass.core.settings.SettingsOverrides
import io.github.yassineh04.firstpass.core.store.PullRequestState
import io.github.yassineh04.firstpass.core.store.RunStatus
import io.github.yassineh04.firstpass.core.webhook.PullRequestCommand
import io.github.yassineh04.firstpass.core.webhook.ReviewTrigger
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class CommandJobHandlerTest {
    private val clock = Clock.fixed(Instant.parse("2026-11-08T10:00:00Z"), ZoneOffset.UTC)
    private val github =
        FakeGitHub().apply { files = listOf(DiffFile("src/A.kt", FileStatus.MODIFIED, "@@ -1,0 +1,1 @@\n+val a = 1")) }
    private val stores = MemoryStores()
    private val quota = QuotaPolicy(QuotaLimits(), clock)
    private val provider =
        ReviewProvider(
            "gemini",
            LlmPort { LlmResult.Success(ModelReview("Reviewed.", emptyList()), "gemini", "gemini-model", 100, 20) },
            ProviderBudget(20_000, 6),
            Int.MAX_VALUE,
        )
    private val handler = newHandler(github, stores)

    private fun newHandler(
        github: FakeGitHub,
        stores: MemoryStores,
    ) = CommandJobHandler(
        github,
        stores,
        stores,
        stores,
        ReviewJobHandler(
            ReviewJobPreparer(github, stores, stores, stores, stores, quota, clock),
            ReviewJobRunner(github, listOf(provider), stores, stores, stores, stores, quota, clock, URL),
        ),
        URL,
    )

    @Test
    fun `reviews the head now, even on a paused pull request whose head was already reviewed`() {
        stores.states[7L to 3] = PullRequestState(7, 3, lastReviewedSha = "head1", paused = true)

        handler.handle(commandJob(PullRequestCommand.REVIEW)) shouldBe
            CommandResult.Reviewed(ReviewJobResult.Finished(RunStatus.NOTHING_NEW))

        github.checkRuns.single().headSha shouldBe "head1"
        stores.runs
            .single()
            .first.trigger shouldBe ReviewTrigger.COMMAND
        stores.states.getValue(7L to 3).paused shouldBe true
        github.comments.shouldBeEmpty()
    }

    @Test
    fun `pauses and resumes the reviews of the pull request, and says so`() {
        handler.handle(commandJob(PullRequestCommand.PAUSE)) shouldBe CommandResult.Answered

        stores.states.getValue(7L to 3).paused shouldBe true
        github.comments.single() shouldContain "FirstPass will not review new pushes to this pull request."

        handler.handle(commandJob(PullRequestCommand.RESUME)) shouldBe CommandResult.Answered

        stores.states.getValue(7L to 3).paused shouldBe false
        github.comments.last() shouldContain "FirstPass will review new pushes to this pull request again."
    }

    @Test
    fun `answers help with the list of commands, in the language of the repository`() {
        stores.dashboardSettings[7] = SettingsOverrides(language = ReviewLanguage.FR)

        handler.handle(commandJob(PullRequestCommand.HELP)) shouldBe CommandResult.Answered

        val reply = github.comments.single()
        reply shouldContain "**Commandes FirstPass**"
        reply shouldContain "- `/firstpass review` : "
        reply shouldContain URL
        stores.states[7L to 3].shouldBeNull()
    }

    @Test
    fun `does nothing, without a word, when the author cannot push to the repository`() {
        for (command in PullRequestCommand.entries) {
            handler.handle(commandJob(command, author = "stranger")) shouldBe
                CommandResult.Ignored(CommandStop.NOT_ALLOWED)
        }

        github.calls.toSet() shouldContainExactly setOf("canPush:stranger")
        stores.states.shouldBeEmptyMap()
    }

    @Test
    fun `does nothing on a repository FirstPass does not review, before any call to GitHub`() {
        val cases: List<(MemoryStores) -> Unit> =
            listOf(
                { it.installations.clear() },
                { it.installations[42] = it.installations.getValue(42).copy(suspended = true) },
                { it.repositories[7] = it.repositories.getValue(7).copy(enabled = false) },
                { it.repositories[7] = it.repositories.getValue(7).copy(repository = SANDBOX.copy(private = true)) },
            )

        cases.forEachIndexed { index, setUp ->
            val stores = MemoryStores().also(setUp)
            val github = FakeGitHub()

            withClue("case $index") {
                newHandler(github, stores).handle(commandJob(PullRequestCommand.PAUSE)) shouldBe
                    CommandResult.Ignored(CommandStop.INACTIVE)
                github.calls.shouldBeEmpty()
            }
        }
    }

    @Test
    fun `does nothing on a closed pull request`() {
        github.pullRequest = pullRequestDetails(open = false)

        for (command in PullRequestCommand.entries) {
            handler.handle(commandJob(command)) shouldBe CommandResult.Ignored(CommandStop.CLOSED)
        }

        github.comments.shouldBeEmpty()
        github.checkRuns.shouldBeEmpty()
        stores.states.shouldBeEmptyMap()
    }

    private fun <K, V> Map<K, V>.shouldBeEmptyMap() = keys.shouldBeEmpty()

    private companion object {
        const val URL = "https://example.org/firstpass"
    }
}
