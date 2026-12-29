<script setup lang="ts">
import { computed, shallowRef, useId, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { RouterLink, useRoute } from 'vue-router'

import { errorMessageKey } from '@/api/errors'
import { errorCodeOf } from '@/api/problem'
import type { Finding, ReviewDetail } from '@/api/types'
import AppSkeleton from '@/components/AppSkeleton.vue'
import EmptyState from '@/components/EmptyState.vue'
import ErrorState from '@/components/ErrorState.vue'
import SeverityBadge from '@/components/SeverityBadge.vue'
import { useApi } from '@/composables/useApi'
import { formatDateTime, formatNumber, formatSeconds } from '@/format'
import { useReposStore } from '@/stores/repos'

const { t, locale } = useI18n()
const route = useRoute()
const api = useApi()
const repos = useReposStore()
const prefix = useId()

const state = shallowRef<'loading' | 'ready' | 'error'>('loading')
const failure = shallowRef('')
const detail = shallowRef<ReviewDetail | null>(null)

async function load() {
  state.value = 'loading'
  try {
    const found = await api.call('get', '/api/v1/reviews/{runId}', {
      path: { runId: String(route.params.runId) },
    })
    repos.remember(found.repository)
    detail.value = found
    state.value = 'ready'
  } catch (error) {
    failure.value = errorCodeOf(error)
    state.value = 'error'
  }
}

watch(() => route.params.runId, load, { immediate: true })

/** The findings by file, files in the order of their first finding. */
const files = computed(() => {
  const byPath = new Map<string, Finding[]>()
  for (const finding of detail.value?.findings ?? []) {
    byPath.set(finding.path, [...(byPath.get(finding.path) ?? []), finding])
  }
  return [...byPath].map(([path, findings]) => ({ path, findings }))
})

/**
 * Whether a finding has feedback to show: it was posted on a line and linked to its comment, or a
 * verdict was read for it. A finding in the summary has neither.
 */
function hasFeedback(finding: Finding): boolean {
  return Boolean(finding.commentUrl) || finding.feedback !== 'NONE'
}

const anyFeedback = computed(() => (detail.value?.findings ?? []).some(hasFeedback))

function lines(finding: Finding): string {
  return finding.startLine && finding.startLine !== finding.line
    ? t('pages.review.lines', { start: finding.startLine, end: finding.line })
    : t('pages.review.line', { line: finding.line })
}
</script>

<template>
  <p v-if="detail">
    <RouterLink
      :to="{ name: 'repository-reviews', params: { repoId: detail.repository.id } }"
      class="text-sm underline underline-offset-4"
    >
      {{ t('pages.review.back', { name: detail.repository.fullName }) }}
    </RouterLink>
  </p>
  <h1 tabindex="-1" class="mt-4 text-3xl font-bold tracking-tight">
    {{
      detail
        ? t('pages.review.heading', { number: detail.review.pullRequest })
        : t('pages.review.title')
    }}
  </h1>

  <AppSkeleton v-if="state === 'loading'" class="mt-6" :label="t('pages.review.loading')" />
  <ErrorState
    v-else-if="state === 'error'"
    class="mt-6 max-w-prose"
    :message="t(errorMessageKey(failure))"
    :retry-label="t('common.retry')"
    @retry="load"
  />
  <template v-else-if="detail">
    <dl class="mt-6 grid gap-x-8 gap-y-3 sm:grid-cols-[max-content_1fr]">
      <dt class="font-medium">{{ t('pages.review.repository') }}</dt>
      <dd class="break-all">{{ detail.repository.fullName }}</dd>
      <dt class="font-medium">{{ t('pages.review.pullRequest') }}</dt>
      <dd>
        <a :href="detail.review.pullRequestUrl" class="underline underline-offset-4">
          {{ t('pages.repository.reviews.onGitHub', { number: detail.review.pullRequest }) }}
        </a>
      </dd>
      <dt class="font-medium">{{ t('pages.review.commit') }}</dt>
      <dd>
        <code>{{ detail.review.headSha.slice(0, 7) }}</code>
      </dd>
      <dt class="font-medium">{{ t('pages.review.trigger') }}</dt>
      <dd>{{ t(`reviewTrigger.${detail.review.trigger}`) }}</dd>
      <dt class="font-medium">{{ t('pages.review.status') }}</dt>
      <dd>{{ t(`reviewStatus.${detail.review.status}`) }}</dd>
      <dt class="font-medium">{{ t('pages.review.started') }}</dt>
      <dd>
        {{ formatDateTime(detail.review.startedAt, locale) }}
        {{
          t('pages.review.duration', { seconds: formatSeconds(detail.review.durationMs, locale) })
        }}
      </dd>
      <dt class="font-medium">{{ t('pages.review.files') }}</dt>
      <dd>
        {{
          t('pages.review.filesCount', {
            reviewed: detail.review.filesReviewed,
            skipped: detail.review.filesSkipped,
          })
        }}
      </dd>
      <dt class="font-medium">{{ t('pages.review.models') }}</dt>
      <dd>
        <ul v-if="detail.review.providers.length > 0">
          <li v-for="provider in detail.review.providers" :key="provider.provider">
            {{
              t('pages.review.modelUsage', {
                model: provider.model ?? provider.provider,
                calls: formatNumber(provider.calls, locale),
                tokens: formatNumber(provider.tokensIn + provider.tokensOut, locale),
              })
            }}
          </li>
        </ul>
        <template v-else>{{ t('pages.review.noModel') }}</template>
      </dd>
    </dl>

    <h2 class="mt-10 text-2xl font-semibold">{{ t('pages.review.findings') }}</h2>
    <EmptyState v-if="files.length === 0" class="mt-4" :title="t('pages.review.noFindings')" />
    <p v-if="anyFeedback" class="mt-2 max-w-prose text-sm text-slate-700 dark:text-slate-300">
      {{ t('pages.review.feedbackNote') }}
    </p>
    <section
      v-for="(file, fileIndex) in files"
      :key="file.path"
      class="mt-6"
      :aria-labelledby="`${prefix}-file-${fileIndex}`"
    >
      <h3 :id="`${prefix}-file-${fileIndex}`" class="text-lg font-semibold break-all">
        <code>{{ file.path }}</code>
      </h3>
      <ul class="mt-3 space-y-4">
        <li
          v-for="finding in file.findings"
          :key="finding.index"
          class="rounded-md border border-slate-300 p-4 dark:border-slate-700"
        >
          <article :aria-labelledby="`${prefix}-finding-${finding.index}`">
            <div class="flex flex-wrap items-center gap-2">
              <SeverityBadge :severity="finding.severity" />
              <span class="text-sm">{{ t(`category.${finding.category}`) }}</span>
              <span class="text-sm text-slate-700 dark:text-slate-300">{{ lines(finding) }}</span>
            </div>
            <h4 :id="`${prefix}-finding-${finding.index}`" class="mt-2 font-semibold">
              {{ finding.title }}
            </h4>
            <!-- The model's text is shown as it is, never as HTML. -->
            <p class="mt-2 break-words whitespace-pre-line">{{ finding.body }}</p>
            <template v-if="finding.suggestion">
              <p class="mt-3 text-sm font-medium">{{ t('pages.review.suggestion') }}</p>
              <!-- Long lines wrap, so the page never scrolls sideways (WCAG 1.4.10). -->
              <pre
                class="mt-1 rounded-md bg-slate-100 p-3 text-sm break-words whitespace-pre-wrap dark:bg-slate-900"
              ><code>{{ finding.suggestion }}</code></pre>
            </template>
            <p class="mt-3 flex flex-wrap gap-x-4 gap-y-1 text-sm">
              <span class="text-slate-700 dark:text-slate-300">
                {{ t(finding.inline ? 'pages.review.inline' : 'pages.review.inSummary') }}
              </span>
              <span v-if="hasFeedback(finding)">
                {{ t('pages.review.feedback', { verdict: t(`feedback.${finding.feedback}`) }) }}
              </span>
              <a
                v-if="finding.commentUrl"
                :href="finding.commentUrl"
                class="underline underline-offset-4"
              >
                {{ t('pages.review.viewComment', { line: finding.line }) }}
              </a>
              <a :href="finding.url" class="underline underline-offset-4">
                {{ t('pages.review.viewCode', { path: finding.path, line: finding.line }) }}
              </a>
            </p>
          </article>
        </li>
      </ul>
    </section>
  </template>
</template>
