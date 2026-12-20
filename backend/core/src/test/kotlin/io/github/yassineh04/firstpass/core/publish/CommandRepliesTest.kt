package io.github.yassineh04.firstpass.core.publish

import io.github.yassineh04.firstpass.core.settings.ReviewLanguage
import io.github.yassineh04.firstpass.core.webhook.PullRequestCommand
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.Test

class CommandRepliesTest {
    @Test
    fun `lists every command with what it does, and links to how FirstPass works`() {
        CommandReplies.reply(PullRequestCommand.HELP, ReviewLanguage.EN, URL) shouldBe
            """
            **FirstPass commands**

            Write one of these at the start of a comment on this pull request. Anyone who can push to the repository can use them.

            - `/firstpass review`: review the whole pull request again, now.
            - `/firstpass pause`: stop reviewing new pushes to this pull request.
            - `/firstpass resume`: review new pushes again.
            - `/firstpass help`: show this list.

            <sub>[How FirstPass works](https://example.org/firstpass)</sub>
            """.trimIndent()
    }

    @Test
    fun `says what pause and resume changed, and how to undo it`() {
        CommandReplies.reply(PullRequestCommand.PAUSE, ReviewLanguage.EN, URL) shouldContain
            "FirstPass will not review new pushes to this pull request. " +
            "`/firstpass resume` turns reviews back on, and `/firstpass review` still reviews it on demand."
        CommandReplies.reply(PullRequestCommand.RESUME, ReviewLanguage.EN, URL) shouldContain
            "FirstPass will review new pushes to this pull request again. `/firstpass review` reviews it now."
    }

    @Test
    fun `answers in French`() {
        val help = CommandReplies.reply(PullRequestCommand.HELP, ReviewLanguage.FR, URL)

        help shouldContain "**Commandes FirstPass**"
        help shouldContain "- `/firstpass pause` : ne plus relire les nouveaux commits de cette pull request."
        help shouldContain "<sub>[Fonctionnement de FirstPass](https://example.org/firstpass)</sub>"
        CommandReplies.reply(PullRequestCommand.PAUSE, ReviewLanguage.FR, URL) shouldContain
            "FirstPass ne relira plus les nouveaux commits de cette pull request."
        CommandReplies.reply(PullRequestCommand.RESUME, ReviewLanguage.FR, URL) shouldContain
            "FirstPass relira de nouveau les nouveaux commits de cette pull request."
    }

    private companion object {
        const val URL = "https://example.org/firstpass"
    }
}
