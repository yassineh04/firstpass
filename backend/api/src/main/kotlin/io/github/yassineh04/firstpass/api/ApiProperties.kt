package io.github.yassineh04.firstpass.api

import org.springframework.boot.context.properties.ConfigurationProperties

/**
 * The settings of the API under `firstpass.*`, from application.properties or the environment
 * (for example `FIRSTPASS_DASHBOARD_ORIGIN`).
 */
@ConfigurationProperties("firstpass")
data class ApiProperties(
    /** The only origin allowed to call the API from a browser: the dashboard (design 9). */
    val dashboardOrigin: String,
)
