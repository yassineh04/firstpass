package io.github.yassineh04.firstpass.persistence

import io.github.yassineh04.firstpass.core.dashboard.SettingsEditorStore
import io.github.yassineh04.firstpass.core.diff.CommentOn
import io.github.yassineh04.firstpass.core.finding.Category
import io.github.yassineh04.firstpass.core.finding.Severity
import io.github.yassineh04.firstpass.core.settings.ConfigProblem
import io.github.yassineh04.firstpass.core.settings.ProviderPreference
import io.github.yassineh04.firstpass.core.settings.ReviewLanguage
import io.github.yassineh04.firstpass.core.settings.SettingsOverrides
import io.github.yassineh04.firstpass.core.store.FileIssue
import io.github.yassineh04.firstpass.core.store.FileSettingsSnapshot
import io.github.yassineh04.firstpass.core.store.RepositorySettingsStore
import io.github.yassineh04.firstpass.core.store.SavedSettings
import software.amazon.awssdk.services.dynamodb.model.AttributeValue

/**
 * The settings of a repository (design 8, access pattern 3): those an admin saves in the dashboard
 * (`REPO#{repoId}`, `SETTINGS`), with who saved them and when, and the copy of `.firstpass.yml`
 * the review worker last read (`REPO#{repoId}`, `FILE_SETTINGS`, ADR 0017). A setting left unset
 * is not stored, so that it keeps coming from the next source. Choices are stored by their name in
 * FirstPass. Both items go with the repository when it is purged.
 */
class DynamoSettingsStore(
    private val table: FirstPassTable,
) : RepositorySettingsStore,
    SettingsEditorStore {
    override fun settings(repoId: Long): SettingsOverrides? = saved(repoId)?.overrides

    override fun saved(repoId: Long): SavedSettings? =
        table.get(Keys.of(Keys.repository(repoId), SETTINGS))?.let {
            SavedSettings(overridesOf(it), it.stringOrNull("updatedBy"), it.instantOrNull("updatedAt"))
        }

    /** Replaces the dashboard settings of [repoId]; the dashboard is its only writer. */
    override fun save(
        repoId: Long,
        settings: SavedSettings,
    ) {
        val audit =
            mapOf(
                "updatedBy" to settings.updatedBy?.let(Values::s),
                "updatedAt" to settings.updatedAt?.let(Values::time),
            )
        table.put(Keys.of(Keys.repository(repoId), SETTINGS) + overridesItem(settings.overrides) + present(audit))
    }

    override fun recordFile(
        repoId: Long,
        snapshot: FileSettingsSnapshot,
    ) {
        val copy =
            mapOf(
                "ref" to Values.s(snapshot.ref),
                "readAt" to Values.time(snapshot.readAt),
                "found" to Values.bool(snapshot.found),
                "issues" to AttributeValue.fromL(snapshot.issues.map(::issueItem)),
            )
        val overrides = snapshot.overrides?.let(::overridesItem).orEmpty()
        table.put(Keys.of(Keys.repository(repoId), FILE_SETTINGS) + copy + overrides)
    }

    override fun fileSettings(repoId: Long): FileSettingsSnapshot? =
        table.get(Keys.of(Keys.repository(repoId), FILE_SETTINGS))?.let {
            FileSettingsSnapshot(
                ref = it.string("ref"),
                readAt = it.instantOrNull("readAt") ?: throw CorruptItemException("readAt"),
                overrides = if (it.flag("found")) overridesOf(it) else null,
                issues = it["issues"]?.l().orEmpty().map { issue -> issueOf(issue.m()) },
            )
        }

    private companion object {
        const val SETTINGS = "SETTINGS"
        const val FILE_SETTINGS = "FILE_SETTINGS"
    }
}

private fun overridesOf(item: Item) =
    SettingsOverrides(
        enabled = item["enabled"]?.bool(),
        include = item.stringList("include"),
        exclude = item.stringList("exclude"),
        language = item.stringOrNull("language")?.let(ReviewLanguage::valueOf),
        severityThreshold = item.stringOrNull("severityThreshold")?.let(Severity::valueOf),
        maxComments = item["maxComments"]?.n()?.toInt(),
        focus = item.stringList("focus")?.map(Category::valueOf)?.toSet(),
        commentOn = item.stringOrNull("commentOn")?.let(CommentOn::valueOf),
        suggestions = item["suggestions"]?.bool(),
        instructions = item.stringOrNull("instructions"),
        maxChangedLines = item["maxChangedLines"]?.n()?.toInt(),
        skipDrafts = item["skipDrafts"]?.bool(),
        skipBotAuthors = item["skipBotAuthors"]?.bool(),
        provider = item.stringOrNull("provider")?.let(ProviderPreference::valueOf),
    )

private fun overridesItem(settings: SettingsOverrides): Item =
    present(
        mapOf(
            "enabled" to settings.enabled?.let(Values::bool),
            "include" to settings.include?.let(Values::list),
            "exclude" to settings.exclude?.let(Values::list),
            "language" to settings.language?.let { Values.s(it.name) },
            "severityThreshold" to settings.severityThreshold?.let { Values.s(it.name) },
            "maxComments" to settings.maxComments?.let(Values::n),
            "focus" to settings.focus?.let { focus -> Values.list(focus.map { it.name }) },
            "commentOn" to settings.commentOn?.let { Values.s(it.name) },
            "suggestions" to settings.suggestions?.let(Values::bool),
            "instructions" to settings.instructions?.let(Values::s),
            "maxChangedLines" to settings.maxChangedLines?.let(Values::n),
            "skipDrafts" to settings.skipDrafts?.let(Values::bool),
            "skipBotAuthors" to settings.skipBotAuthors?.let(Values::bool),
            "provider" to settings.provider?.let { Values.s(it.name) },
        ),
    )

private fun issueItem(issue: FileIssue): AttributeValue =
    AttributeValue.fromM(
        present(mapOf("setting" to issue.setting?.let(Values::s), "problem" to Values.s(issue.problem.name))),
    )

private fun issueOf(item: Item) = FileIssue(item.stringOrNull("setting"), ConfigProblem.valueOf(item.string("problem")))

/** The attributes that have a value; DynamoDB stores no null for an unset one. */
private fun present(attributes: Map<String, AttributeValue?>): Item =
    attributes.mapNotNull { (name, value) -> value?.let { name to it } }.toMap()
