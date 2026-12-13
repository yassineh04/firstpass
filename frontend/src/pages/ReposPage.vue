<script setup lang="ts">
import { computed, onMounted, reactive, shallowRef, useId } from 'vue'
import { useI18n } from 'vue-i18n'
import { RouterLink } from 'vue-router'

import { errorMessageKey } from '@/api/errors'
import { errorCodeOf } from '@/api/problem'
import type { Installation, Repository } from '@/api/types'
import AppButton from '@/components/AppButton.vue'
import AppDialog from '@/components/AppDialog.vue'
import AppSkeleton from '@/components/AppSkeleton.vue'
import AppSwitch from '@/components/AppSwitch.vue'
import AppToast from '@/components/AppToast.vue'
import DataTable from '@/components/DataTable.vue'
import type { DataColumn } from '@/components/dataTable'
import EmptyState from '@/components/EmptyState.vue'
import ErrorState from '@/components/ErrorState.vue'
import { useApi } from '@/composables/useApi'
import { config } from '@/config'
import { formatDate, formatDateTime, formatNumber } from '@/format'
import { useReposStore } from '@/stores/repos'

const { t, locale } = useI18n()
const api = useApi()
const repos = useReposStore()

const state = shallowRef<'loading' | 'ready' | 'error'>('loading')
const failure = shallowRef('')
const toast = shallowRef<{ message: string; tone: 'success' | 'error' } | null>(null)
/** Repositories whose change is being saved. */
const saving = reactive(new Set<number>())
/** The private repository waiting for its admin's consent, while the dialog is open. */
const consentFor = shallowRef<Repository | null>(null)
const headingPrefix = useId()

const columns = computed<DataColumn[]>(() => [
  { key: 'name', label: t('pages.repos.columns.name') },
  { key: 'visibility', label: t('pages.repos.columns.visibility') },
  { key: 'permission', label: t('pages.repos.columns.permission') },
  { key: 'reviews', label: t('pages.repos.columns.reviews') },
])

async function load() {
  state.value = 'loading'
  try {
    await repos.load(api)
    state.value = 'ready'
  } catch (error) {
    failure.value = errorCodeOf(error)
    state.value = 'error'
  }
}

onMounted(load)

/** Today's reviews of an installation in words, and whether its daily limit is reached. */
function usageOf(installation: Installation) {
  const usage = repos.usageOf(installation.id)
  if (!usage) {
    return null
  }
  const count = t('pages.repos.usage', {
    reviews: formatNumber(usage.reviews, locale.value),
    limit: formatNumber(usage.limit, locale.value),
  })
  const resets = t('pages.repos.resets', { when: formatDateTime(usage.resetsAt, locale.value) })
  return { text: `${count} ${resets}`, reached: usage.reviews >= usage.limit }
}

const usageByInstallation = computed(
  () =>
    new Map(repos.installations.map((installation) => [installation.id, usageOf(installation)])),
)

/** The switch asks for a change; turning on a private repository first needs consent. */
function requestChange(repository: Repository, enabled: boolean) {
  if (enabled && repository.private) {
    consentFor.value = repository
  } else {
    void change(repository, enabled, false)
  }
}

function acceptConsent() {
  const repository = consentFor.value
  consentFor.value = null
  if (repository) {
    void change(repository, true, true)
  }
}

async function change(repository: Repository, enabled: boolean, consent: boolean) {
  saving.add(repository.id)
  try {
    const updated = await repos.setEnabled(api, repository.id, enabled, consent)
    const key = updated.enabled ? 'pages.repos.turnedOn' : 'pages.repos.turnedOff'
    toast.value = { tone: 'success', message: t(key, { name: updated.fullName }) }
  } catch (error) {
    const reason = t(errorMessageKey(errorCodeOf(error)))
    toast.value = {
      tone: 'error',
      message: t('pages.repos.changeFailed', { name: repository.fullName, reason }),
    }
  } finally {
    saving.delete(repository.id)
  }
}
</script>

<template>
  <h1 tabindex="-1" class="text-3xl font-bold tracking-tight">{{ t('pages.repos.title') }}</h1>
  <p class="mt-4 max-w-prose text-slate-700 dark:text-slate-300">{{ t('pages.repos.intro') }}</p>

  <AppToast
    class="mt-6"
    :message="toast?.message"
    :tone="toast?.tone"
    :dismiss-label="t('common.dismiss')"
    @dismiss="toast = null"
  />

  <AppSkeleton v-if="state === 'loading'" class="mt-6" :label="t('pages.repos.loading')" />
  <ErrorState
    v-else-if="state === 'error'"
    class="mt-6 max-w-prose"
    :message="t(errorMessageKey(failure))"
    :retry-label="t('common.retry')"
    @retry="load"
  />
  <EmptyState
    v-else-if="repos.installations.length === 0"
    class="mt-6"
    :title="t('pages.repos.empty.title')"
    :message="t('pages.repos.empty.body')"
  >
    <AppButton v-if="config.installUrl" :href="config.installUrl">
      {{ t('pages.home.install') }}
    </AppButton>
  </EmptyState>
  <template v-else>
    <section
      v-for="installation in repos.installations"
      :key="installation.id"
      class="mt-10"
      :aria-labelledby="`${headingPrefix}-${installation.id}`"
    >
      <h2 :id="`${headingPrefix}-${installation.id}`" class="text-2xl font-semibold">
        {{ installation.account }}
      </h2>
      <p v-if="installation.suspended" class="mt-2 font-medium text-amber-900 dark:text-amber-200">
        {{ t('pages.repos.suspended') }}
      </p>
      <template v-if="usageByInstallation.get(installation.id)">
        <p class="mt-2 text-slate-700 dark:text-slate-300">
          {{ usageByInstallation.get(installation.id)?.text }}
        </p>
        <p
          v-if="usageByInstallation.get(installation.id)?.reached"
          class="mt-1 font-medium text-amber-900 dark:text-amber-200"
        >
          {{ t('pages.repos.limitReached') }}
        </p>
      </template>

      <DataTable
        v-if="repos.repositoriesOf(installation.id).length > 0"
        class="mt-4"
        :caption="t('pages.repos.tableCaption', { account: installation.account })"
        :columns="columns"
        :rows="repos.repositoriesOf(installation.id)"
        :row-key="(repository: Repository) => repository.id"
      >
        <template #name="{ row }">
          <RouterLink
            :to="{ name: 'repository-reviews', params: { repoId: row.id } }"
            class="break-all underline underline-offset-4"
          >
            {{ row.fullName }}
          </RouterLink>
        </template>
        <template #visibility="{ row }">
          {{ t(row.private ? 'pages.repos.visibility.private' : 'pages.repos.visibility.public') }}
        </template>
        <template #permission="{ row }">
          {{ t(`pages.repos.permissions.${row.permission}`) }}
        </template>
        <template #reviews="{ row }">
          <AppSwitch
            :checked="row.enabled"
            :label="t('pages.repos.switchLabel', { name: row.fullName })"
            :on-text="t('pages.repos.on')"
            :off-text="t('pages.repos.off')"
            :disabled="row.permission !== 'ADMIN'"
            :busy="saving.has(row.id)"
            :description="row.permission === 'ADMIN' ? undefined : t('pages.repos.adminOnly')"
            @change="requestChange(row, $event)"
          />
          <p
            v-if="row.private && row.consent"
            class="mt-1 text-sm text-slate-700 dark:text-slate-300"
          >
            {{
              t('pages.repos.consentGiven', {
                login: row.consent.by,
                date: formatDate(row.consent.at, locale),
              })
            }}
          </p>
        </template>
      </DataTable>
      <EmptyState
        v-else
        class="mt-4"
        :title="t('pages.repos.noRepositories.title')"
        :message="t('pages.repos.noRepositories.body')"
      />
    </section>
  </template>

  <AppDialog
    :open="consentFor !== null"
    :title="t('pages.repos.consent.title', { name: consentFor?.fullName ?? '' })"
    @close="consentFor = null"
  >
    <p>{{ t('pages.repos.consent.intro', { name: consentFor?.fullName ?? '' }) }}</p>
    <ul class="list-disc space-y-1 ps-6">
      <li>{{ t('pages.repos.consent.sent') }}</li>
      <li>{{ t('pages.repos.consent.gemini') }}</li>
      <li>{{ t('pages.repos.consent.groq') }}</li>
    </ul>
    <p>{{ t('pages.repos.consent.record') }}</p>
    <p>
      <RouterLink to="/how-it-works" class="underline underline-offset-4">
        {{ t('pages.repos.consent.learnMore') }}
      </RouterLink>
    </p>
    <template #actions>
      <!-- The safer choice gets the focus first. -->
      <AppButton variant="secondary" autofocus @click="consentFor = null">
        {{ t('common.cancel') }}
      </AppButton>
      <AppButton @click="acceptConsent">{{ t('pages.repos.consent.accept') }}</AppButton>
    </template>
  </AppDialog>
</template>
