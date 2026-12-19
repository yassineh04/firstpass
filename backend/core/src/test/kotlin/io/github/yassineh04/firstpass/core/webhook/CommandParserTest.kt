package io.github.yassineh04.firstpass.core.webhook

import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class CommandParserTest {
    @Test
    fun `reads the four commands, in any case`() {
        CommandParser.parse("/firstpass review") shouldBe PullRequestCommand.REVIEW
        CommandParser.parse("/firstpass pause") shouldBe PullRequestCommand.PAUSE
        CommandParser.parse("/firstpass resume") shouldBe PullRequestCommand.RESUME
        CommandParser.parse("/firstpass help") shouldBe PullRequestCommand.HELP
        CommandParser.parse("/FirstPass Review") shouldBe PullRequestCommand.REVIEW
    }

    @Test
    fun `reads the command on the first line, whatever follows it`() {
        CommandParser.parse("  /firstpass review please\r\nThe last push fixed the lookup.") shouldBe
            PullRequestCommand.REVIEW
        CommandParser.parse("\n\t/firstpass   pause  ") shouldBe PullRequestCommand.PAUSE
    }

    @Test
    fun `answers help to the bare command`() {
        CommandParser.parse("/firstpass") shouldBe PullRequestCommand.HELP
        CommandParser.parse("/firstpass\nWhat can you do?") shouldBe PullRequestCommand.HELP
    }

    @Test
    fun `finds no command elsewhere in a comment, in an unknown word or in a longer name`() {
        for (body in listOf(
            "",
            "Thanks! /firstpass review",
            "LGTM\n/firstpass review",
            "/firstpass approve",
            "/firstpass merge",
            "/firstpassreview",
            "/first pass review",
            "`/firstpass review`",
        )) {
            CommandParser.parse(body).shouldBeNull()
        }
    }
}
