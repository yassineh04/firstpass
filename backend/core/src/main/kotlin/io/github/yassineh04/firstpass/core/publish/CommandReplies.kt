package io.github.yassineh04.firstpass.core.publish

import io.github.yassineh04.firstpass.core.settings.ReviewLanguage
import io.github.yassineh04.firstpass.core.webhook.PullRequestCommand

/**
 * The comments that answer `/firstpass pause`, `resume` and `help`, with a link to how FirstPass
 * works. `review` has no reply of its own, as its check run answers it; asked anyway, it gets the list.
 */
object CommandReplies {
    fun reply(
        command: PullRequestCommand,
        language: ReviewLanguage,
        transparencyUrl: String,
    ): String {
        val texts = PublishTexts.of(language)
        val text =
            when (command) {
                PullRequestCommand.PAUSE -> texts.paused
                PullRequestCommand.RESUME -> texts.resumed
                PullRequestCommand.HELP, PullRequestCommand.REVIEW -> help(texts)
            }
        return "$text\n\n<sub>[${texts.howItWorks}]($transparencyUrl)</sub>"
    }

    private fun help(texts: PublishTexts): String {
        val commands =
            PullRequestCommand.entries.joinToString("\n") {
                "- `/firstpass ${it.name.lowercase()}`${texts.colon} ${texts.commandDoes.getValue(it)}"
            }
        return "**${texts.commandsTitle}**\n\n${texts.commandsIntro}\n\n$commands"
    }
}
