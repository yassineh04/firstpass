package io.github.yassineh04.firstpass.api

import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.info.Info
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/**
 * The title and version of the OpenAPI description, the contract in openapi.json. The version is
 * the version of the routes under /api/v1, not the version of the build.
 */
@Configuration
class OpenApiConfiguration {
    @Bean
    fun openApi(): OpenAPI = OpenAPI().info(Info().title("FirstPass dashboard API").version("v1"))
}
