package io.github.yassineh04.firstpass.api.auth

import io.github.yassineh04.firstpass.api.FailureProblemFilter
import io.github.yassineh04.firstpass.api.ProblemResponses
import io.github.yassineh04.firstpass.core.auth.SignInService
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.annotation.web.invoke
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.web.SecurityFilterChain
import org.springframework.web.filter.CorsFilter

/**
 * Every route needs a session token, except health, the sign-in routes and the OpenAPI
 * description. The API keeps no HTTP session and sets no cookie: the token travels in the
 * Authorization header only, so a forged cross-site request carries no credentials, and CSRF
 * protection is not needed.
 */
@Configuration
class SecurityConfiguration {
    @Bean
    fun securityFilterChain(
        http: HttpSecurity,
        signIn: SignInService,
        problems: ProblemResponses,
    ): SecurityFilterChain {
        http {
            // Uses the CORS settings of WebConfiguration, before any other filter of Spring Security.
            cors { }
            addFilterAfter<CorsFilter>(FailureProblemFilter(problems))
            csrf { disable() }
            sessionManagement { sessionCreationPolicy = SessionCreationPolicy.STATELESS }
            authorizeHttpRequests {
                PUBLIC_ROUTES.forEach { authorize(it, permitAll) }
                authorize(anyRequest, authenticated)
            }
            oauth2ResourceServer {
                jwt { jwtAuthenticationConverter = SessionTokenConverter(signIn) }
                authenticationEntryPoint = problems
                accessDeniedHandler = problems
            }
            exceptionHandling {
                authenticationEntryPoint = problems
                accessDeniedHandler = problems
            }
        }
        return http.build()
    }

    private companion object {
        val PUBLIC_ROUTES =
            listOf(
                "/api/v1/health",
                "/api/v1/auth/login",
                "/api/v1/auth/callback",
                "/api/v1/auth/exchange",
                "/api/v1/openapi.json",
                // Spring Boot's error page, which reports failures that happen outside the controllers.
                "/error",
            )
    }
}
