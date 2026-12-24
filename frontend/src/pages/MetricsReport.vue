<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'

import type { Category, RepositoryMetrics, Severity } from '@/api/types'
import BarChart from '@/components/BarChart.vue'
import type { Bar } from '@/components/barChart'
import ChartWithTable from '@/components/ChartWithTable.vue'
import DataTable from '@/components/DataTable.vue'
import type { DataColumn } from '@/components/dataTable'
import EmptyState from '@/components/EmptyState.vue'
import SeverityBadge from '@/components/SeverityBadge.vue'
import { formatDate, formatDayRange, formatNumber, formatPercent, formatSeconds } from '@/format'
import { acceptanceRate, averageMs, largestFirst, type WeekMetrics, weeksOf } from '@/metrics'

/**
 * The activity of a repository over a period: totals, reviews per week, and findings by severity
 * and by category. Each chart comes with a summary and a table (see ChartWithTable).
 */
const props = defineProps<{
  metrics: RepositoryMetrics
  /** The length of the period, in weeks, as the reader chose it. */
  weeks: number
}>()

const { t, locale } = useI18n()

/** A row of the table of findings by severity or by category, its numbers written out. */
interface BreakdownRow<K extends string> {
  key: K
  count: string
  share: string
}

const number = (value: number) => formatNumber(value, locale.value)
const sumOf = (counts: readonly { count: number }[]) =>
  counts.reduce((sum, each) => sum + each.count, 0)

const totals = computed(() => props.metrics.totals)
const weekly = computed(() => weeksOf(props.metrics.days))
const findingCount = computed(() => sumOf(totals.value.bySeverity))

const span = computed(() =>
  t('pages.repository.metrics.activity.span', {
    from: formatDate(props.metrics.from, locale.value, 'UTC'),
    to: formatDate(props.metrics.to, locale.value, 'UTC'),
  }),
)

function weekLabel(week: WeekMetrics) {
  return formatDayRange(week.from, week.to, locale.value)
}

function duration(durationMsTotal: number, reviews: number) {
  const average = averageMs(durationMsTotal, reviews)
  return average === null
    ? t('pages.repository.metrics.weekly.noReview')
    : t('pages.repository.metrics.figures.seconds', {
        seconds: formatSeconds(average, locale.value),
      })
}

const acceptance = computed(() => {
  const rate = acceptanceRate(totals.value.accepted, totals.value.rejected)
  return rate === null ? null : formatPercent(rate, locale.value)
})

const weeklyBars = computed<Bar[]>(() =>
  weekly.value.map((week) => ({
    key: week.from,
    label: weekLabel(week),
    value: week.reviews,
    text: number(week.reviews),
  })),
)

const weeklySummary = computed(() => {
  // The earliest of the busiest weeks; this summary only shows when there was a review.
  const busiest = largestFirst(weekly.value.map((week) => ({ week, count: week.reviews })))[0]
  return t(
    'pages.repository.metrics.weekly.summary',
    {
      count: number(totals.value.reviews),
      weeks: props.weeks,
      week: busiest ? weekLabel(busiest.week) : '',
      most: number(busiest?.count ?? 0),
    },
    totals.value.reviews,
  )
})

const weeklyColumns = computed<DataColumn[]>(() =>
  (['week', 'reviews', 'duration', 'posted', 'summarized', 'accepted', 'rejected'] as const).map(
    (key) => ({ key, label: t(`pages.repository.metrics.weekly.columns.${key}`) }),
  ),
)

/**
 * The bars, summary and table rows of the findings by one dimension, severity or category. It
 * only shows when there is at least one finding.
 */
function breakdown<K extends string>(
  counts: readonly { key: K; count: number }[],
  name: (key: K) => string,
  summaryKey: string,
) {
  const total = sumOf(counts)
  const top = largestFirst(counts)[0]
  return {
    bars: counts.map<Bar<K>>((each) => ({
      key: each.key,
      label: name(each.key),
      value: each.count,
      text: number(each.count),
    })),
    summary: t(
      summaryKey,
      { count: number(total), name: top ? name(top.key) : '', most: number(top?.count ?? 0) },
      total,
    ),
    rows: counts.map<BreakdownRow<K>>((each) => ({
      key: each.key,
      count: number(each.count),
      share: formatPercent(each.count / total, locale.value),
    })),
  }
}

// Severities keep their order, from critical to nit; categories go from the most frequent.
const severities = computed(() =>
  breakdown<Severity>(
    totals.value.bySeverity.map((each) => ({ key: each.severity, count: each.count })),
    (severity) => t(`severity.${severity}`),
    'pages.repository.metrics.severities.summary',
  ),
)
const categories = computed(() =>
  breakdown<Category>(
    largestFirst(totals.value.byCategory).map((each) => ({
      key: each.category,
      count: each.count,
    })),
    (category) => t(`category.${category}`),
    'pages.repository.metrics.categories.summary',
  ),
)

function breakdownColumns(first: 'severities' | 'categories') {
  return computed<DataColumn[]>(() => [
    { key: 'key', label: t(`pages.repository.metrics.${first}.column`) },
    { key: 'count', label: t('pages.repository.metrics.findingsColumn') },
    { key: 'share', label: t('pages.repository.metrics.shareColumn') },
  ])
}
const severityColumns = breakdownColumns('severities')
const categoryColumns = breakdownColumns('categories')
</script>

<template>
  <div class="space-y-8">
    <!-- Read out when another period arrives, so a screen reader hears the change. -->
    <p aria-live="polite" class="text-slate-700 dark:text-slate-300">{{ span }}</p>

    <EmptyState
      v-if="totals.reviews === 0"
      :title="t('pages.repository.metrics.empty.title', { weeks })"
      :message="t('pages.repository.metrics.empty.body')"
    />
    <template v-else>
      <dl class="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <div class="rounded-lg border border-slate-300 p-4 dark:border-slate-700">
          <dt class="text-sm text-slate-700 dark:text-slate-300">
            {{ t('pages.repository.metrics.figures.reviews') }}
          </dt>
          <dd class="mt-1 text-3xl font-semibold">{{ number(totals.reviews) }}</dd>
        </div>
        <div class="rounded-lg border border-slate-300 p-4 dark:border-slate-700">
          <dt class="text-sm text-slate-700 dark:text-slate-300">
            {{ t('pages.repository.metrics.figures.duration') }}
          </dt>
          <dd class="mt-1 text-3xl font-semibold">
            {{ duration(totals.durationMsTotal, totals.reviews) }}
          </dd>
        </div>
        <div class="rounded-lg border border-slate-300 p-4 dark:border-slate-700">
          <dt class="text-sm text-slate-700 dark:text-slate-300">
            {{ t('pages.repository.metrics.figures.findings') }}
          </dt>
          <dd class="mt-1 text-3xl font-semibold">
            {{ number(totals.findingsPosted + totals.findingsSummarized) }}
          </dd>
          <dd class="text-sm text-slate-700 dark:text-slate-300">
            {{
              t('pages.repository.reviews.findingsCount', {
                posted: number(totals.findingsPosted),
                summarized: number(totals.findingsSummarized),
              })
            }}
          </dd>
        </div>
        <div class="rounded-lg border border-slate-300 p-4 dark:border-slate-700">
          <dt class="text-sm text-slate-700 dark:text-slate-300">
            {{ t('pages.repository.metrics.figures.acceptance') }}
          </dt>
          <template v-if="acceptance">
            <dd class="mt-1 text-3xl font-semibold">{{ acceptance }}</dd>
            <dd class="text-sm text-slate-700 dark:text-slate-300">
              {{
                t('pages.repository.metrics.figures.acceptanceDetail', {
                  accepted: number(totals.accepted),
                  rejected: number(totals.rejected),
                })
              }}
            </dd>
          </template>
          <dd v-else class="mt-2 font-medium">
            {{ t('pages.repository.metrics.figures.noFeedback') }}
          </dd>
        </div>
      </dl>

      <ChartWithTable :title="t('pages.repository.metrics.weekly.title')" :summary="weeklySummary">
        <template #chart><BarChart :bars="weeklyBars" /></template>
        <template #table>
          <DataTable
            :caption="t('pages.repository.metrics.weekly.title')"
            :columns="weeklyColumns"
            :rows="weekly"
            :row-key="(week: WeekMetrics) => week.from"
          >
            <template #week="{ row }">{{ weekLabel(row) }}</template>
            <template #reviews="{ row }">{{ number(row.reviews) }}</template>
            <template #duration="{ row }">
              {{ duration(row.durationMsTotal, row.reviews) }}
            </template>
            <template #posted="{ row }">{{ number(row.findingsPosted) }}</template>
            <template #summarized="{ row }">{{ number(row.findingsSummarized) }}</template>
            <template #accepted="{ row }">{{ number(row.accepted) }}</template>
            <template #rejected="{ row }">{{ number(row.rejected) }}</template>
          </DataTable>
        </template>
      </ChartWithTable>

      <p v-if="findingCount === 0" class="text-slate-700 dark:text-slate-300">
        {{ t('pages.repository.metrics.noFindings') }}
      </p>
      <template v-else>
        <ChartWithTable
          :title="t('pages.repository.metrics.severities.title')"
          :summary="severities.summary"
        >
          <template #chart>
            <BarChart :bars="severities.bars">
              <template #label="{ bar }"><SeverityBadge :severity="bar.key" /></template>
            </BarChart>
          </template>
          <template #table>
            <DataTable
              :caption="t('pages.repository.metrics.severities.title')"
              :columns="severityColumns"
              :rows="severities.rows"
              :row-key="(row: BreakdownRow<Severity>) => row.key"
            >
              <template #key="{ row }"><SeverityBadge :severity="row.key" /></template>
              <template #count="{ row }">{{ row.count }}</template>
              <template #share="{ row }">{{ row.share }}</template>
            </DataTable>
          </template>
        </ChartWithTable>

        <ChartWithTable
          :title="t('pages.repository.metrics.categories.title')"
          :summary="categories.summary"
        >
          <template #chart><BarChart :bars="categories.bars" /></template>
          <template #table>
            <DataTable
              :caption="t('pages.repository.metrics.categories.title')"
              :columns="categoryColumns"
              :rows="categories.rows"
              :row-key="(row: BreakdownRow<Category>) => row.key"
            >
              <template #key="{ row }">{{ t(`category.${row.key}`) }}</template>
              <template #count="{ row }">{{ row.count }}</template>
              <template #share="{ row }">{{ row.share }}</template>
            </DataTable>
          </template>
        </ChartWithTable>
      </template>
    </template>
  </div>
</template>
