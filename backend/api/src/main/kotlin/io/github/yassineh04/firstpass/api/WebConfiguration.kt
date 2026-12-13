package io.github.yassineh04.firstpass.api

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.web.cors.CorsConfiguration
import org.springframework.web.cors.UrlBasedCorsConfigurationSource

/**
 * CORS limited to the dashboard's origin, with the methods and headers listed one by one
 * (design 9): a page served from any other origin cannot read the API's answers. Spring Security
 * applies it before its own filters, so its answers (401, 403) carry the headers too, and the
 * dashboard can tell an expired session from a network error.
 */
@Configuration
class WebConfiguration(
    private val properties: ApiProperties,
) {
    @Bean
    fun corsConfigurationSource(): UrlBasedCorsConfigurationSource {
        val dashboard =
            CorsConfiguration().apply {
                allowedOrigins = listOf(properties.dashboardOrigin)
                allowedMethods = listOf("GET", "POST", "PUT", "PATCH")
                allowedHeaders = listOf("Authorization", "Content-Type")
                maxAge = MAX_AGE_SECONDS
            }
        return UrlBasedCorsConfigurationSource().apply { registerCorsConfiguration("/api/**", dashboard) }
    }

    private companion object {
        const val MAX_AGE_SECONDS = 3600L
    }
}
