package io.github.yassineh04.firstpass.api.dashboard

import io.github.yassineh04.firstpass.core.dashboard.DashboardService
import io.github.yassineh04.firstpass.core.dashboard.DashboardStore
import io.github.yassineh04.firstpass.core.dashboard.MetricsReader
import io.github.yassineh04.firstpass.core.dashboard.MetricsService
import io.github.yassineh04.firstpass.core.dashboard.ReviewCounts
import io.github.yassineh04.firstpass.core.dashboard.ReviewHistoryService
import io.github.yassineh04.firstpass.core.dashboard.ReviewHistoryStore
import io.github.yassineh04.firstpass.core.dashboard.SettingsEditorStore
import io.github.yassineh04.firstpass.core.dashboard.SettingsService
import io.github.yassineh04.firstpass.core.quota.QuotaLimits
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock

@Configuration
class DashboardConfiguration {
    /** The daily limits are the review worker's: both use the defaults of [QuotaLimits]. */
    @Bean
    fun dashboardService(
        store: DashboardStore,
        counts: ReviewCounts,
        clock: Clock,
    ) = DashboardService(store, counts, QuotaLimits(), clock)

    @Bean
    fun settingsService(
        store: DashboardStore,
        settings: SettingsEditorStore,
        clock: Clock,
    ) = SettingsService(store, settings, clock)

    @Bean
    fun reviewHistoryService(
        store: DashboardStore,
        history: ReviewHistoryStore,
    ) = ReviewHistoryService(store, history)

    @Bean
    fun metricsService(
        store: DashboardStore,
        metrics: MetricsReader,
        clock: Clock,
    ) = MetricsService(store, metrics, clock)
}
