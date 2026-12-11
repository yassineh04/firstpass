package io.github.yassineh04.firstpass.api

import org.springframework.beans.factory.ObjectProvider
import org.springframework.boot.info.BuildProperties
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/** The state of the API and its version. */
data class Health(
    val status: String,
    val version: String,
)

/** GET /api/v1/health: public, answers as soon as the API runs (design 9). */
@RestController
@RequestMapping("/api/v1")
class HealthController(
    build: ObjectProvider<BuildProperties>,
) {
    // The version comes from build-info.properties, written by the build; "unknown" without it.
    private val version = build.ifAvailable?.version ?: "unknown"

    @GetMapping("/health")
    fun health() = Health(status = "ok", version = version)
}
