package io.github.yassineh04.firstpass.core.dashboard

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class GitHubLinksTest {
    @Test
    fun `links to a pull request of the repository`() {
        GitHubLinks.pullRequest("octo/app", 42) shouldBe "https://github.com/octo/app/pull/42"
    }

    @Test
    fun `links to a line of a file as it was at the reviewed commit`() {
        GitHubLinks.line("octo/app", "a1b2c3", "src/main/App.kt", 12) shouldBe
            "https://github.com/octo/app/blob/a1b2c3/src/main/App.kt#L12"
    }

    @Test
    fun `encodes each part of the path, so that no name changes the link`() {
        GitHubLinks.line("octo/app", "a1b2c3", "docs/My notes #1?.md", 3) shouldBe
            "https://github.com/octo/app/blob/a1b2c3/docs/My%20notes%20%231%3F.md#L3"
        GitHubLinks.line("octo/app", "a1b2c3", "src/Café.kt", 1) shouldBe
            "https://github.com/octo/app/blob/a1b2c3/src/Caf%C3%A9.kt#L1"
    }

    @Test
    fun `keeps an address on github dot com`() {
        GitHubLinks.onGitHub("https://github.com/octo/app/pull/3#discussion_r900") shouldBe
            "https://github.com/octo/app/pull/3#discussion_r900"
    }

    @Test
    fun `drops any other address, so that a stored one never becomes another kind of link`() {
        listOf(
            null,
            "",
            "javascript:alert(1)",
            "http://github.com/octo/app/pull/3",
            "https://github.com.example.org/octo/app/pull/3",
            "https://example.org/https://github.com/octo/app",
            "//github.com/octo/app/pull/3",
        ).map(GitHubLinks::onGitHub) shouldBe List(7) { null }
    }
}
