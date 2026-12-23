package io.github.yassineh04.firstpass.api

import io.github.yassineh04.firstpass.core.auth.SignInStore
import io.github.yassineh04.firstpass.core.dashboard.DashboardStore
import io.github.yassineh04.firstpass.core.dashboard.MetricsReader
import io.github.yassineh04.firstpass.core.dashboard.ReviewCounts
import io.github.yassineh04.firstpass.core.dashboard.ReviewHistoryStore
import io.github.yassineh04.firstpass.core.dashboard.SettingsEditorStore
import io.github.yassineh04.firstpass.persistence.DynamoInstallationStore
import io.github.yassineh04.firstpass.persistence.DynamoMetricsStore
import io.github.yassineh04.firstpass.persistence.DynamoReviewRunStore
import io.github.yassineh04.firstpass.persistence.DynamoSettingsStore
import io.github.yassineh04.firstpass.persistence.DynamoSignInStore
import io.github.yassineh04.firstpass.persistence.DynamoUsageStore
import io.github.yassineh04.firstpass.persistence.FirstPassTable
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Lazy
import java.time.Clock

/** The stores of the API, all on the single FirstPass table (ADR 0004). */
@Configuration
class StorageConfiguration(
    private val properties: ApiProperties,
) {
    /**
     * One DynamoDB client for every store. Lazy, so that it is only built when a store needs it:
     * the tests replace every store with a fake and never reach DynamoDB.
     */
    @Bean
    @Lazy
    fun firstPassTable(): FirstPassTable {
        val dynamo = properties.dynamodb
        val table =
            FirstPassTable.fromSettings(
                mapOf(
                    "DYNAMODB_ENDPOINT" to dynamo.endpoint,
                    "DYNAMODB_TABLE" to dynamo.table,
                ),
            )
        // Local only: on AWS, Terraform creates the table.
        if (dynamo.endpoint.isNotBlank()) table.createIfMissing()
        return table
    }

    @Bean
    fun signInStore(table: FirstPassTable): SignInStore = DynamoSignInStore(table)

    @Bean
    fun dashboardStore(table: FirstPassTable): DashboardStore = DynamoInstallationStore(table)

    /** Reads the review runs the worker wrote; the clock hides the expired ones. */
    @Bean
    fun reviewHistoryStore(
        table: FirstPassTable,
        clock: Clock,
    ): ReviewHistoryStore = DynamoReviewRunStore(table, clock)

    @Bean
    fun settingsEditorStore(table: FirstPassTable): SettingsEditorStore = DynamoSettingsStore(table)

    /** Reads the daily counters the worker adds each review to; the clock hides the expired days. */
    @Bean
    fun metricsReader(
        table: FirstPassTable,
        clock: Clock,
    ): MetricsReader = DynamoMetricsStore(table, clock)

    /** Reads the review counters only: the API never calls a model, so it needs no provider names. */
    @Bean
    fun reviewCounts(table: FirstPassTable): ReviewCounts = DynamoUsageStore(table, providers = emptyList())
}
