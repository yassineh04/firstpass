package io.github.yassineh04.firstpass.api.auth

import io.github.yassineh04.firstpass.core.auth.Session
import io.github.yassineh04.firstpass.core.auth.SignInService
import org.springframework.core.convert.converter.Converter
import org.springframework.security.authentication.AbstractAuthenticationToken
import org.springframework.security.oauth2.jose.jws.MacAlgorithm
import org.springframework.security.oauth2.jwt.JwsHeader
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.jwt.JwtClaimsSet
import org.springframework.security.oauth2.jwt.JwtEncoder
import org.springframework.security.oauth2.jwt.JwtEncoderParameters
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException
import java.time.Clock

/** Signs the session JWT of design 9 and ADR 0006: HS256, claims sub, login and jti, valid as long as the session. */
class SessionTokens(
    private val encoder: JwtEncoder,
    private val clock: Clock,
) {
    fun issue(session: Session): String {
        val claims =
            JwtClaimsSet
                .builder()
                .subject(session.user.id.toString())
                .claim(LOGIN, session.user.login)
                .id(session.id)
                .issuedAt(clock.instant())
                .expiresAt(session.expiresAt)
                .build()
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).tokenValue
    }

    private companion object {
        const val LOGIN = "login"
    }
}

/** A request signed in with a valid token whose session still exists: the session is its principal. */
class SessionAuthentication(
    val session: Session,
    private val token: Jwt,
) : AbstractAuthenticationToken(emptyList()) {
    init {
        super.setAuthenticated(true)
    }

    override fun getPrincipal(): Session = session

    override fun getCredentials(): Jwt = token

    override fun getName(): String = session.user.login
}

/**
 * Turns a token whose signature and expiry are valid into its session. The session must still
 * exist and belong to the token's subject: signing out deletes it, so the token stops working at
 * once (design 10).
 */
class SessionTokenConverter(
    private val signIn: SignInService,
) : Converter<Jwt, AbstractAuthenticationToken> {
    override fun convert(token: Jwt): AbstractAuthenticationToken {
        val session =
            token.id
                ?.let(signIn::session)
                ?.takeIf { it.user.id.toString() == token.subject }
                ?: throw InvalidBearerTokenException("The session has ended")
        return SessionAuthentication(session, token)
    }
}
