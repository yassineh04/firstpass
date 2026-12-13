<script setup lang="ts">
import { computed, nextTick, shallowRef, useTemplateRef, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { RouterLink, useRoute } from 'vue-router'

import { errorMessageKey } from '@/api/errors'
import { errorCodeOf } from '@/api/problem'
import type { Review } from '@/api/types'
import AppButton from '@/components/AppButton.vue'
import AppSkeleton from '@/components/AppSkeleton.vue'
import DataTable from '@/components/DataTable.vue'
import type { DataColumn } from '@/components/dataTable'
import EmptyState from '@/components/EmptyState.vue'
import ErrorState from '@/components/ErrorState.vue'
import { useApi } from '@/composables/useApi'
import { formatDateTime } from '@/format'
import { useReposStore } from '@/stores/repos'

const { t, locale } = useI18n()
const route = useRoute()
const api = useApi()
const repos = useReposStore()

const state = shallowRef<'loading' | 'ready' | 'error'>('loading')
const failure = shallowRef('')
const reviews = shallowRef<Review[]>([])
/** The cursor of the next page; null once every review is shown. */
const next = shallowRef<string | null>(null)
const loadingMore = shallowRef(false)
const moreFailure = shallowRef<string | null>(null)
const results = useTemplateRef<HTMLElement>('results')
const end = useTemplateRef<HTMLElement>('end')

const repoId = computed(() => Number(route.params.repoId))

const columns = computed<DataColumn[]>(() => [
  { key: 'review', label: t('pages.repository.reviews.columns.review') },
  { key: 'started', label: t('pages.repository.reviews.columns.started') },
  { key: 'status', label: t('pages.repository.reviews.columns.status') },
  { key: 'findings', label: t('pages.repository.reviews.columns.findings') },
  { key: 'github', label: t('pages.repository.reviews.columns.github') },
])

async function load() {
  state.value = 'loading'
  moreFailure.value = null
  try {
    const page = await api.call('get', '/api/v1/repos/{repoId}/reviews', {
      path: { repoId: repoId.value },
    })
    repos.remember(page.repository)
    reviews.value = page.reviews
    next.value = page.next ?? null
    state.value = 'ready'
  } catch (error) {
    failure.value = errorCodeOf(error)
    state.value = 'error'
  }
}

watch(repoId, load, { immediate: true })

/** Adds the next page, then moves the focus to its first review, or to the end of the list. */
async function loadMore() {
  const cursor = next.value
  if (!cursor || loadingMore.value) {
    return
  }
  loadingMore.value = true
  moreFailure.value = null
  const shown = reviews.value.length
  try {
    const page = await api.call('get', '/api/v1/repos/{repoId}/reviews', {
      path: { repoId: repoId.value },
      query: { cursor },
    })
    reviews.value = [...reviews.value, ...page.reviews]
    // A full page can be followed by an empty one without a cursor: the list then just ends.
    next.value = page.next ?? null
    await nextTick()
    const links = results.value?.querySelectorAll<HTMLElement>('[data-review-link]')
    const first = page.reviews.length > 0 ? links?.[shown] : undefined
    ;(first ?? end.value)?.focus()
  } catch (error) {
    moreFailure.value = errorCodeOf(error)
  } finally {
    loadingMore.value = false
  }
}
</script>

<template>
  <AppSkeleton v-if="state === 'loading'" :label="t('pages.repository.reviews.loading')" />
  <ErrorState
    v-else-if="state === 'error'"
    class="max-w-prose"
    :message="t(errorMessageKey(failure))"
    :retry-label="t('common.retry')"
    @retry="load"
  />
  <EmptyState
    v-else-if="reviews.length === 0"
    :title="t('pages.repository.reviews.empty.title')"
    :message="t('pages.repository.reviews.empty.body')"
  />
  <div v-else ref="results">
    <p class="mb-4 text-slate-700 dark:text-slate-300">
      {{ t('pages.repository.reviews.intro') }}
    </p>
    <DataTable
      :caption="t('pages.repository.reviews.caption')"
      :columns="columns"
      :rows="reviews"
      :row-key="(review: Review) => review.runId"
    >
      <template #review="{ row }">
        <RouterLink
          :to="{ name: 'review', params: { runId: row.runId } }"
          data-review-link
          class="underline underline-offset-4"
        >
          {{ t('pages.repository.reviews.pullRequest', { number: row.pullRequest }) }}
        </RouterLink>
      </template>
      <template #started="{ row }">{{ formatDateTime(row.startedAt, locale) }}</template>
      <template #status="{ row }">{{ t(`reviewStatus.${row.status}`) }}</template>
      <template #findings="{ row }">
        {{
          t('pages.repository.reviews.findingsCount', {
            posted: row.findingsPosted,
            summarized: row.findingsSummarized,
          })
        }}
      </template>
      <template #github="{ row }">
        <a :href="row.pullRequestUrl" class="underline underline-offset-4">
          {{ t('pages.repository.reviews.onGitHub', { number: row.pullRequest }) }}
        </a>
      </template>
    </DataTable>

    <div class="mt-6" aria-live="polite">
      <p v-if="moreFailure" class="mb-3 text-red-800 dark:text-red-200">
        {{ t(errorMessageKey(moreFailure)) }}
      </p>
      <AppButton v-if="next" variant="secondary" :aria-busy="loadingMore" @click="loadMore">
        {{
          t(loadingMore ? 'pages.repository.reviews.loadingMore' : 'pages.repository.reviews.more')
        }}
      </AppButton>
      <p v-else ref="end" tabindex="-1" class="text-slate-700 dark:text-slate-300">
        {{ t('pages.repository.reviews.end', reviews.length) }}
      </p>
    </div>
  </div>
</template>
