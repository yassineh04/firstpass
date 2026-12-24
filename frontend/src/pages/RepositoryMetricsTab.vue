<script setup lang="ts">
import { computed, shallowRef, useId, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRoute } from 'vue-router'

import { errorMessageKey } from '@/api/errors'
import { errorCodeOf } from '@/api/problem'
import type { RepositoryMetrics, Usage } from '@/api/types'
import AppSkeleton from '@/components/AppSkeleton.vue'
import ErrorState from '@/components/ErrorState.vue'
import { useApi } from '@/composables/useApi'
import { formatDateTime, formatNumber } from '@/format'
import { useReposStore } from '@/stores/repos'

import MetricsReport from './MetricsReport.vue'

const { t, locale } = useI18n()
const route = useRoute()
const api = useApi()
const repos = useReposStore()
const prefix = useId()

/** The periods to choose from, in weeks; the API keeps the daily counts for 120 days. */
const periods = [4, 12] as const
const weeks = shallowRef<(typeof periods)[number]>(4)

const state = shallowRef<'loading' | 'ready' | 'error'>('loading')
const failure = shallowRef('')
const metrics = shallowRef<RepositoryMetrics | null>(null)
/** The period of the metrics shown, which can lag behind the one chosen while it loads. */
const shownWeeks = shallowRef<number>(weeks.value)
/** Today's reviews of the installation the repository belongs to. */
const usage = shallowRef<Usage | null>(null)
/** While another period loads, the charts shown stay, dimmed, instead of a skeleton. */
const refreshing = shallowRef(false)
/** Numbers the loads, so an answer that comes after a newer request is dropped. */
let latest = 0

const repoId = computed(() => Number(route.params.repoId))

async function load() {
  const ticket = ++latest
  const asked = weeks.value
  if (metrics.value) {
    refreshing.value = true
  } else {
    state.value = 'loading'
  }
  try {
    const [found, today] = await Promise.all([
      api.call('get', '/api/v1/repos/{repoId}/metrics', {
        path: { repoId: repoId.value },
        query: { days: asked * 7 },
      }),
      api.call('get', '/api/v1/usage'),
    ])
    if (ticket === latest) {
      repos.remember(found.repository)
      metrics.value = found
      shownWeeks.value = asked
      usage.value =
        today.find((each) => each.installationId === found.repository.installationId) ?? null
      state.value = 'ready'
    }
  } catch (error) {
    if (ticket === latest) {
      failure.value = errorCodeOf(error)
      state.value = 'error'
    }
  }
  if (ticket === latest) {
    refreshing.value = false
  }
}

watch(
  repoId,
  () => {
    // Another repository starts afresh: its numbers have nothing to do with the ones shown.
    metrics.value = null
    void load()
  },
  { immediate: true },
)
watch(weeks, load)

const number = (value: number) => formatNumber(value, locale.value)

/** How much of the daily limit is used, from 0 to 100, for the meter. */
function usedPercent(today: Usage) {
  return Math.min(100, (today.reviews / Math.max(1, today.limit)) * 100)
}
</script>

<template>
  <AppSkeleton v-if="state === 'loading'" :label="t('pages.repository.metrics.loading')" />
  <ErrorState
    v-else-if="state === 'error'"
    class="max-w-prose"
    :message="t(errorMessageKey(failure))"
    :retry-label="t('common.retry')"
    @retry="load"
  />
  <div v-else-if="metrics" class="space-y-10">
    <section v-if="usage" :aria-labelledby="`${prefix}-today`">
      <h2 :id="`${prefix}-today`" class="text-2xl font-semibold">
        {{ t('pages.repository.metrics.today.title') }}
      </h2>
      <p class="mt-2 text-slate-700 dark:text-slate-300">
        {{ t('pages.repos.usage', { reviews: number(usage.reviews), limit: number(usage.limit) }) }}
        {{ t('pages.repos.resets', { when: formatDateTime(usage.resetsAt, locale) }) }}
      </p>
      <!-- The sentence above says the same: the meter only pictures it. -->
      <div aria-hidden="true" class="mt-3 h-3 max-w-md rounded-full bg-blue-100 dark:bg-blue-950">
        <div
          data-meter
          class="h-3 rounded-full bg-blue-700 dark:bg-blue-500"
          :style="{ width: `${usedPercent(usage)}%` }"
        />
      </div>
      <p class="mt-3 text-slate-700 dark:text-slate-300">
        {{ t('pages.repository.metrics.today.shared', { account: usage.account }) }}
      </p>
      <p
        v-if="usage.reviews >= usage.limit"
        class="mt-1 font-medium text-amber-900 dark:text-amber-200"
      >
        {{ t('pages.repos.limitReached') }}
      </p>
    </section>

    <section :aria-labelledby="`${prefix}-activity`">
      <h2 :id="`${prefix}-activity`" class="text-2xl font-semibold">
        {{ t('pages.repository.metrics.activity.title') }}
      </h2>
      <fieldset class="mt-4">
        <legend class="text-sm font-semibold">
          {{ t('pages.repository.metrics.activity.period') }}
        </legend>
        <div class="mt-1 flex flex-wrap gap-x-6">
          <label
            v-for="period in periods"
            :key="period"
            class="inline-flex min-h-11 cursor-pointer items-center gap-2"
          >
            <input
              v-model="weeks"
              type="radio"
              :name="`${prefix}-period`"
              :value="period"
              class="h-4 w-4 accent-blue-700 dark:accent-blue-300"
            />
            {{ t('pages.repository.metrics.activity.weeks', { weeks: period }) }}
          </label>
        </div>
      </fieldset>

      <MetricsReport
        class="mt-4"
        :class="{ 'opacity-60': refreshing }"
        :aria-busy="refreshing"
        :metrics="metrics"
        :weeks="shownWeeks"
        data-results
      />
    </section>
  </div>
</template>
