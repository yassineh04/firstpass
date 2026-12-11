package io.github.yassineh04.firstpass.api

import org.springframework.context.annotation.Configuration
import org.springframework.web.servlet.config.annotation.CorsRegistry
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer

/**
 * CORS limited to the dashboard's origin, with the methods and headers listed one by one
 * (design 9): a page served from any other origin cannot read the API's answers.
 */
@Configuration
class WebConfiguration(
    private val properties: ApiProperties,
) : WebMvcConfigurer {
    override fun addCorsMappings(registry: CorsRegistry) {
        registry
            .addMapping("/api/**")
            .allowedOrigins(properties.dashboardOrigin)
            .allowedMethods("GET", "POST", "PUT", "PATCH")
            .allowedHeaders("Authorization", "Content-Type")
            .maxAge(MAX_AGE_SECONDS)
    }

    private companion object {
        const val MAX_AGE_SECONDS = 3600L
    }
}
