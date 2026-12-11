package io.github.yassineh04.firstpass.persistence

import io.github.yassineh04.firstpass.core.auth.ExchangeCode
import io.github.yassineh04.firstpass.core.auth.GitHubUser
import io.github.yassineh04.firstpass.core.auth.PendingSignIn
import io.github.yassineh04.firstpass.core.auth.RepoPermission
import io.github.yassineh04.firstpass.core.auth.Session
import io.github.yassineh04.firstpass.core.auth.SignInStore
import software.amazon.awssdk.services.dynamodb.model.AttributeValue
import java.time.Instant

/**
 * The sign-in records (design 8): pending sign-ins (`OAUTH#{state}`), exchange codes
 * (`EXCHANGE#{code}`) and sessions (`SESSION#{id}`, access pattern 11), each under `META`. Each
 * one has an `expiresAt` for TTL; core rejects expired records, as TTL deletes them late. A state
 * and an exchange code are taken in one DeleteItem, so that each is used once.
 */
class DynamoSignInStore(
    private val table: FirstPassTable,
) : SignInStore {
    override fun savePendingSignIn(pending: PendingSignIn) =
        table.put(
            Keys.of("$OAUTH${pending.state}", Keys.META) +
                mapOf(
                    "codeVerifier" to Values.s(pending.codeVerifier),
                    "returnTo" to Values.s(pending.returnTo),
                    Attr.EXPIRES_AT to Values.expiry(pending.expiresAt),
                ),
        )

    override fun takePendingSignIn(state: String): PendingSignIn? =
        table.take(Keys.of("$OAUTH$state", Keys.META))?.let {
            PendingSignIn(state, it.string("codeVerifier"), it.string("returnTo"), it.expiry())
        }

    override fun saveExchangeCode(exchange: ExchangeCode) =
        table.put(
            Keys.of("$EXCHANGE${exchange.code}", Keys.META) +
                mapOf(
                    "sessionId" to Values.s(exchange.sessionId),
                    Attr.EXPIRES_AT to Values.expiry(exchange.expiresAt),
                ),
        )

    override fun takeExchangeCode(code: String): ExchangeCode? =
        table
            .take(
                Keys.of("$EXCHANGE$code", Keys.META),
            )?.let { ExchangeCode(code, it.string("sessionId"), it.expiry()) }

    override fun saveSession(session: Session) {
        val permissions =
            session.repoPermissions.map { (repoId, permission) ->
                repoId.toString() to
                    Values.s(permission.name)
            }
        table.put(
            buildMap {
                putAll(sessionKey(session.id))
                put("userId", Values.n(session.user.id))
                put("login", Values.s(session.user.login))
                session.user.avatarUrl?.let { put("avatarUrl", Values.s(it)) }
                put("installationIds", AttributeValue.fromL(session.installationIds.map(Values::n)))
                put("repoPermissions", AttributeValue.fromM(permissions.toMap()))
                put(Attr.EXPIRES_AT, Values.expiry(session.expiresAt))
            },
        )
    }

    override fun session(id: String): Session? =
        table.get(sessionKey(id))?.let { item ->
            Session(
                id = id,
                user = GitHubUser(item.long("userId"), item.string("login"), item.stringOrNull("avatarUrl")),
                installationIds =
                    item
                        .getValue("installationIds")
                        .l()
                        .map { it.n().toLong() }
                        .toSet(),
                repoPermissions =
                    item.getValue("repoPermissions").m().entries.associate { (repoId, permission) ->
                        repoId.toLong() to RepoPermission.valueOf(permission.s())
                    },
                expiresAt = item.expiry(),
            )
        }

    override fun deleteSession(id: String) = table.delete(sessionKey(id))

    private fun sessionKey(id: String) = Keys.of("$SESSION$id", Keys.META)

    private fun Item.expiry(): Instant = Instant.ofEpochSecond(long(Attr.EXPIRES_AT))

    private companion object {
        const val OAUTH = "OAUTH#"
        const val EXCHANGE = "EXCHANGE#"
        const val SESSION = "SESSION#"
    }
}
