package io.github.yassineh04.firstpass.core.dashboard

import io.github.yassineh04.firstpass.core.auth.GitHubUser
import io.github.yassineh04.firstpass.core.auth.RepoPermission
import io.github.yassineh04.firstpass.core.auth.Session
import io.github.yassineh04.firstpass.core.quota.QuotaLimits
import io.github.yassineh04.firstpass.core.store.InstallationRecord
import io.github.yassineh04.firstpass.core.store.RepositoryRecord
import io.github.yassineh04.firstpass.core.webhook.RepositoryRef
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class DashboardServiceTest {
    private val now = Instant.parse("2026-12-11T23:30:00.123456789Z")
    private val store = MemoryDashboardStore()
    private val counts = mutableMapOf<Pair<Long, String>, Int>()
    private val service =
        DashboardService(
            store,
            { ids, day -> ids.mapNotNull { id -> counts[id to day]?.let { id to it } }.toMap() },
            QuotaLimits(reviewsPerInstallationPerDay = 20),
            Clock.fixed(now, ZoneOffset.UTC),
        )

    private val app = RepositoryRef(7, "octo/app", private = false)
    private val secret = RepositoryRef(8, "octo/secret", private = true)
    private val docs = RepositoryRef(9, "octo/docs", private = false)
    private val hidden = RepositoryRef(10, "octo/hidden", private = false)
    private val elsewhere = RepositoryRef(11, "other/tool", private = false)

    /** octocat can reach installations 42 and 44: admin of 7 and 8, writer on 9, nothing on 10. */
    private val session =
        Session(
            id = "session-1",
            user = GitHubUser(5, "octocat", null),
            installationIds = setOf(42, 44),
            repoPermissions =
                mapOf(
                    7L to RepoPermission.ADMIN,
                    8L to RepoPermission.ADMIN,
                    9L to RepoPermission.WRITE,
                    11L to RepoPermission.ADMIN,
                ),
            expiresAt = now.plusSeconds(3600),
        )

    init {
        store.installations[42] = InstallationRecord(42, "octo", "Organization", suspended = false)
        store.installations[43] = InstallationRecord(43, "other", "User", suspended = false)
        store.installations[45] = InstallationRecord(45, "Alpha", "User", suspended = true)
        listOf(app, secret, docs, hidden).forEach {
            store.add(RepositoryRecord(42, it, enabled = !it.private, consentAt = null))
        }
        store.add(RepositoryRecord(43, elsewhere, enabled = true, consentAt = null))
    }

    @Test
    fun `lists the installations of the session that FirstPass has recorded, by account name`() {
        val withSuspended = session.copy(installationIds = setOf(42, 44, 45))

        service.installations(withSuspended).map { it.installationId } shouldContainExactly listOf(45L, 42L)
        service.installations(session.copy(installationIds = emptySet())).shouldBeEmpty()
    }

    @Test
    fun `lists the repositories the user can see in one of their installations, with their permission`() {
        val repositories = service.repositories(session, 42)

        repositories?.map { it.record.repository to it.permission } shouldBe
            listOf(
                app to RepoPermission.ADMIN,
                docs to RepoPermission.WRITE,
                secret to RepoPermission.ADMIN,
            )
    }

    @Test
    fun `shows nothing of an installation outside the session, even one FirstPass knows`() {
        service.repositories(session, 43).shouldBeNull()
        service.repositories(session, 44) shouldBe emptyList()
    }

    @Test
    fun `lets an admin disable and enable a public repository without consent`() {
        val disabled = service.change(session, repoId = 7, enabled = false, consent = false)

        disabled shouldBe RepositoryChange.Changed(DashboardRepository(record(42, app, false), RepoPermission.ADMIN))
        store.repository(7)?.enabled shouldBe false
        service.change(session, repoId = 7, enabled = true, consent = false)
        store.repository(7) shouldBe record(42, app, true)
    }

    @Test
    fun `enables a private repository only with the admin's consent, and records who consented and when`() {
        service.change(session, repoId = 8, enabled = true, consent = false) shouldBe RepositoryChange.ConsentRequired
        store.repository(8)?.enabled shouldBe false

        val enabled = service.change(session, repoId = 8, enabled = true, consent = true)

        val consented = record(42, secret, true).copy(consentBy = "octocat", consentAt = now.truncatedToMillis())
        enabled shouldBe RepositoryChange.Changed(DashboardRepository(consented, RepoPermission.ADMIN))
        store.repository(8) shouldBe consented
        consented.reviewable shouldBe true
    }

    @Test
    fun `keeps the last consent when a private repository is disabled, and asks for a new one to enable it again`() {
        service.change(session, repoId = 8, enabled = true, consent = true)

        service.change(session, repoId = 8, enabled = false, consent = false)

        store.repository(8) shouldBe
            record(42, secret, false).copy(consentBy = "octocat", consentAt = now.truncatedToMillis())
        service.change(session, repoId = 8, enabled = true, consent = false) shouldBe RepositoryChange.ConsentRequired
    }

    @Test
    fun `refuses a user who is not admin of the repository, and changes nothing`() {
        service.change(session, repoId = 9, enabled = false, consent = false) shouldBe RepositoryChange.Forbidden
        service.change(session.copy(repoPermissions = mapOf(7L to RepoPermission.READ)), 7, false, false) shouldBe
            RepositoryChange.Forbidden

        store.repository(9)?.enabled shouldBe true
        store.repository(7)?.enabled shouldBe true
        store.saved.shouldBeEmpty()
    }

    @Test
    fun `answers not found for a repository the user cannot see, unknown to FirstPass, or in another installation`() {
        service.change(session, repoId = 10, enabled = false, consent = false) shouldBe RepositoryChange.NotFound
        val unknown = session.copy(repoPermissions = mapOf(12L to RepoPermission.ADMIN))
        service.change(unknown, repoId = 12, enabled = false, consent = false) shouldBe RepositoryChange.NotFound
        service.change(session, repoId = 11, enabled = false, consent = false) shouldBe RepositoryChange.NotFound

        store.saved.shouldBeEmpty()
    }

    @Test
    fun `answers not found when the repository is purged before its new status is saved`() {
        store.gone += 7

        service.change(session, repoId = 7, enabled = false, consent = false) shouldBe RepositoryChange.NotFound
    }

    @Test
    fun `reports today's reviews of each installation against the daily limit, reset at midnight UTC`() {
        counts[42L to "2026-12-11"] = 3
        counts[42L to "2026-12-10"] = 20
        val withSuspended = session.copy(installationIds = setOf(42, 45))

        val midnight = Instant.parse("2026-12-12T00:00:00Z")
        service.usage(withSuspended) shouldContainExactly
            listOf(
                InstallationUsage(45, "Alpha", reviews = 0, limit = 20, resetsAt = midnight),
                InstallationUsage(42, "octo", reviews = 3, limit = 20, resetsAt = midnight),
            )
    }

    private fun record(
        installationId: Long,
        repository: RepositoryRef,
        enabled: Boolean,
    ) = RepositoryRecord(installationId, repository, enabled, consentAt = null)

    private fun Instant.truncatedToMillis(): Instant = Instant.ofEpochMilli(toEpochMilli())
}

/** The dashboard's view of the table, in memory; [gone] repositories vanish just before a save. */
private class MemoryDashboardStore : DashboardStore {
    val installations = mutableMapOf<Long, InstallationRecord>()
    private val repositories = mutableMapOf<Long, RepositoryRecord>()
    val gone = mutableSetOf<Long>()
    val saved = mutableListOf<RepositoryRecord>()

    fun add(record: RepositoryRecord) {
        repositories[record.repository.id] = record
    }

    override fun installations(installationIds: Collection<Long>) = installationIds.mapNotNull(installations::get)

    override fun repositories(installationId: Long) =
        repositories.values.filter { it.installationId == installationId }.sortedBy { it.repository.id }

    override fun repository(repoId: Long) = repositories[repoId]

    override fun saveStatus(repository: RepositoryRecord): Boolean {
        val id = repository.repository.id
        if (id in gone || id !in repositories) return false
        val known = repositories.getValue(id)
        repositories[id] =
            known.copy(
                enabled = repository.enabled,
                consentBy = repository.consentBy ?: known.consentBy,
                consentAt = repository.consentAt ?: known.consentAt,
            )
        saved += repository
        return true
    }
}
