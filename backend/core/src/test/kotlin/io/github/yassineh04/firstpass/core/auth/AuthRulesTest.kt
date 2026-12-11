package io.github.yassineh04.firstpass.core.auth

import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class AuthRulesTest {
    @Test
    fun `computes the PKCE challenge of RFC 7636`() {
        // The example of RFC 7636, appendix B.
        Pkce.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk") shouldBe
            "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"
    }

    @Test
    fun `keeps a dashboard route, and replaces anything that could lead to another site`() {
        ReturnPath.sanitize("/repos/42") shouldBe "/repos/42"
        ReturnPath.sanitize("/reviews/abc-123_x") shouldBe "/reviews/abc-123_x"
        listOf(
            null,
            "",
            "repos",
            "//evil.example",
            // A protocol-relative address: rejected for its double slash alone.
            "//evil",
            "https://evil.example",
            "/\\evil.example",
            "/repos?next=https://evil.example",
            "/" + "a".repeat(200),
        ).forEach { ReturnPath.sanitize(it) shouldBe ReturnPath.DEFAULT }
    }

    @Test
    fun `turns GitHub's flags into the strongest permission they give`() {
        RepoPermission.of(admin = true, maintain = false, push = false, triage = false, pull = false) shouldBe
            RepoPermission.ADMIN
        RepoPermission.of(admin = false, maintain = true, push = false, triage = false, pull = true) shouldBe
            RepoPermission.WRITE
        RepoPermission.of(admin = false, maintain = false, push = true, triage = false, pull = true) shouldBe
            RepoPermission.WRITE
        RepoPermission.of(admin = false, maintain = false, push = false, triage = true, pull = false) shouldBe
            RepoPermission.READ
        RepoPermission.of(admin = false, maintain = false, push = false, triage = false, pull = true) shouldBe
            RepoPermission.READ
        RepoPermission.of(admin = false, maintain = false, push = false, triage = false, pull = false).shouldBeNull()
    }

    @Test
    fun `lets a stronger permission do what a weaker one does, and not the reverse`() {
        RepoPermission.ADMIN.allows(RepoPermission.READ) shouldBe true
        RepoPermission.WRITE.allows(RepoPermission.WRITE) shouldBe true
        RepoPermission.WRITE.allows(RepoPermission.ADMIN) shouldBe false
        RepoPermission.READ.allows(RepoPermission.WRITE) shouldBe false
    }

    @Test
    fun `never prints a user token`() {
        UserToken("ghu_not-a-real-token").toString() shouldBe "UserToken(****)"
    }
}
