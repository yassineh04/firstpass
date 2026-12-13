<script setup lang="ts">
import { computed, nextTick, ref, shallowRef, useId, useTemplateRef, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRoute } from 'vue-router'

import { errorMessageKey } from '@/api/errors'
import { ApiError, errorCodeOf } from '@/api/problem'
import type { RepositorySettings, Setting, SettingError } from '@/api/types'
import AppButton from '@/components/AppButton.vue'
import AppSkeleton from '@/components/AppSkeleton.vue'
import AppToast from '@/components/AppToast.vue'
import DataTable from '@/components/DataTable.vue'
import type { DataColumn } from '@/components/dataTable'
import ErrorState from '@/components/ErrorState.vue'
import { useApi } from '@/composables/useApi'
import { formatDateTime, formatNumber } from '@/format'
import { useReposStore } from '@/stores/repos'

import {
  bodyOf,
  errorText,
  type FieldValue,
  fieldKind,
  fieldsOf,
  settingErrorsOf,
} from './settingsForm'

const { t, te, locale } = useI18n()
const route = useRoute()
const api = useApi()
const repos = useReposStore()

const state = shallowRef<'loading' | 'ready' | 'error'>('loading')
const failure = shallowRef('')
const view = shallowRef<RepositorySettings | null>(null)
const fields = ref<Record<string, FieldValue>>({})
const errors = shallowRef<SettingError[]>([])
const saving = shallowRef(false)
const toast = shallowRef<{ message: string; tone: 'success' | 'error' } | null>(null)
const summary = useTemplateRef<HTMLElement>('summary')
const prefix = useId()

const repoId = computed(() => Number(route.params.repoId))
const isAdmin = computed(() => view.value?.repository.permission === 'ADMIN')
const editable = computed(() => view.value?.settings.filter((setting) => setting.expected) ?? [])

const columns = computed<DataColumn[]>(() => [
  { key: 'setting', label: t('pages.repository.settings.columns.setting') },
  { key: 'value', label: t('pages.repository.settings.columns.value') },
  { key: 'source', label: t('pages.repository.settings.columns.source') },
])

function show(loaded: RepositorySettings) {
  view.value = loaded
  fields.value = fieldsOf(loaded)
  repos.remember(loaded.repository)
}

async function load() {
  state.value = 'loading'
  errors.value = []
  toast.value = null
  try {
    show(
      await api.call('get', '/api/v1/repos/{repoId}/settings', { path: { repoId: repoId.value } }),
    )
    state.value = 'ready'
  } catch (error) {
    failure.value = errorCodeOf(error)
    state.value = 'error'
  }
}

watch(repoId, load, { immediate: true })

async function save() {
  const current = view.value
  if (!current || saving.value) {
    return
  }
  saving.value = true
  toast.value = null
  try {
    show(
      await api.call('put', '/api/v1/repos/{repoId}/settings', {
        path: { repoId: repoId.value },
        body: bodyOf(current, fields.value),
      }),
    )
    errors.value = []
    toast.value = { tone: 'success', message: t('pages.repository.settings.saved') }
  } catch (error) {
    const found =
      error instanceof ApiError && error.code === 'invalid_settings'
        ? settingErrorsOf(error.problem?.errors)
        : []
    if (found.length > 0) {
      errors.value = found
      // The summary lists every wrong setting; the focus goes there first.
      await nextTick()
      summary.value?.focus()
    } else {
      errors.value = []
      toast.value = { tone: 'error', message: t(errorMessageKey(errorCodeOf(error))) }
    }
  } finally {
    saving.value = false
  }
}

const fieldId = (key: string) => `${prefix}-${key}`
const hintId = (key: string) => `${prefix}-${key}-hint`
const errorId = (key: string) => `${prefix}-${key}-error`
const fileNoteId = (key: string) => `${prefix}-${key}-file`

/** The translated name of a setting, or its key when the dashboard does not know it. */
function labelOf(key: string): string {
  return te(`settings.${key}.label`) ? t(`settings.${key}.label`) : key
}

function errorOf(key: string): SettingError | undefined {
  return errors.value.find((error) => error.setting === key)
}

function errorMessage(error: SettingError): string {
  const rule = view.value?.settings.find((setting) => setting.key === error.setting)?.expected
  const text = errorText(error, rule)
  return t(text.key, text.values)
}

function describedBy(setting: Setting): string {
  return [
    hintId(setting.key),
    setting.source === 'FILE' ? fileNoteId(setting.key) : null,
    errorOf(setting.key) ? errorId(setting.key) : null,
  ]
    .filter(Boolean)
    .join(' ')
}

function hintOf(setting: Setting): string {
  const expected = setting.expected
  const hint = t(`settings.${setting.key}.hint`)
  if (expected?.kind === 'whole_number') {
    return `${hint} ${t('pages.repository.settings.range', {
      min: formatNumber(expected.min ?? 0, locale.value),
      max: formatNumber(expected.max ?? 0, locale.value),
    })}`
  }
  if (expected?.kind === 'patterns') {
    return `${hint} ${t('pages.repository.settings.patternsHint', {
      maxItems: expected.maxItems ?? 0,
      maxLength: expected.maxLength ?? 0,
    })}`
  }
  if (expected?.maxLength) {
    const used = String(fields.value[setting.key] ?? '').length
    return `${hint} ${t('pages.repository.settings.characters', {
      used: formatNumber(used, locale.value),
      max: formatNumber(expected.maxLength, locale.value),
    })}`
  }
  return hint
}

/** A value as the page shows it; the values themselves are those of the file. */
function display(value: unknown): string {
  if (typeof value === 'boolean') {
    return t(value ? 'common.yes' : 'common.no')
  }
  if (Array.isArray(value)) {
    return value.length > 0 ? value.join(', ') : t('pages.repository.settings.none')
  }
  if (typeof value === 'number') {
    return formatNumber(value, locale.value)
  }
  const text = String(value ?? '')
  return text === '' ? t('pages.repository.settings.none') : text
}

function focusField(key: string) {
  document.getElementById(fieldId(key))?.focus()
}
</script>

<template>
  <AppSkeleton v-if="state === 'loading'" :label="t('pages.repository.settings.loading')" />
  <ErrorState
    v-else-if="state === 'error'"
    class="max-w-prose"
    :message="t(errorMessageKey(failure))"
    :retry-label="t('common.retry')"
    @retry="load"
  />
  <template v-else-if="view">
    <section :aria-labelledby="`${prefix}-in-use`">
      <h2 :id="`${prefix}-in-use`" class="text-2xl font-semibold">
        {{ t('pages.repository.settings.inUse') }}
      </h2>
      <p class="mt-2 max-w-prose text-slate-700 dark:text-slate-300">
        {{ t('pages.repository.settings.order') }}
      </p>
      <DataTable
        class="mt-4"
        :caption="t('pages.repository.settings.inUse')"
        :columns="columns"
        :rows="view.settings"
        :row-key="(setting: Setting) => setting.key"
      >
        <template #setting="{ row }">
          {{ labelOf(row.key) }}
          <code class="ms-1 text-sm font-normal text-slate-700 dark:text-slate-300">{{
            row.key
          }}</code>
        </template>
        <template #value="{ row }">
          <span class="break-words whitespace-pre-line">{{ display(row.value) }}</span>
        </template>
        <template #source="{ row }">{{ t(`settingSource.${row.source}`) }}</template>
      </DataTable>
    </section>

    <section class="mt-10" :aria-labelledby="`${prefix}-file`">
      <h2 :id="`${prefix}-file`" class="text-2xl font-semibold">
        {{ t('pages.repository.settings.file.title') }}
      </h2>
      <p class="mt-2 max-w-prose text-slate-700 dark:text-slate-300">
        <template v-if="!view.file">{{ t('pages.repository.settings.file.notRead') }}</template>
        <template v-else-if="view.file.found">
          {{
            t('pages.repository.settings.file.read', {
              ref: view.file.ref,
              date: formatDateTime(view.file.readAt, locale),
            })
          }}
        </template>
        <template v-else>
          {{
            t('pages.repository.settings.file.missing', {
              ref: view.file.ref,
              date: formatDateTime(view.file.readAt, locale),
            })
          }}
        </template>
      </p>
      <template v-if="view.file && view.file.issues.length > 0">
        <p class="mt-4 font-medium">{{ t('pages.repository.settings.file.issues') }}</p>
        <ul class="mt-2 list-disc space-y-1 ps-6">
          <li v-for="(issue, index) in view.file.issues" :key="index">
            <code v-if="issue.setting" class="me-1">{{ issue.setting }}</code>
            {{ t(`configProblem.${issue.problem}`) }}
          </li>
        </ul>
      </template>
    </section>

    <section class="mt-10" :aria-labelledby="`${prefix}-change`">
      <h2 :id="`${prefix}-change`" class="text-2xl font-semibold">
        {{ t('pages.repository.settings.change') }}
      </h2>
      <p v-if="!isAdmin" class="mt-2 max-w-prose text-slate-700 dark:text-slate-300">
        {{ t('pages.repository.settings.adminOnly') }}
      </p>
      <form v-else class="mt-2 max-w-2xl" novalidate @submit.prevent="save">
        <p class="max-w-prose text-slate-700 dark:text-slate-300">
          {{ t('pages.repository.settings.formIntro') }}
        </p>
        <p v-if="view.updatedBy && view.updatedAt" class="mt-2 text-slate-700 dark:text-slate-300">
          {{
            t('pages.repository.settings.lastSaved', {
              login: view.updatedBy,
              date: formatDateTime(view.updatedAt, locale),
            })
          }}
        </p>

        <AppToast
          class="mt-4"
          :message="toast?.message"
          :tone="toast?.tone"
          :dismiss-label="t('common.dismiss')"
          @dismiss="toast = null"
        />

        <div
          v-if="errors.length > 0"
          ref="summary"
          tabindex="-1"
          class="mt-4 rounded-md border-2 border-red-700 p-4 dark:border-red-400"
          :aria-labelledby="`${prefix}-summary`"
          role="group"
        >
          <h3 :id="`${prefix}-summary`" class="font-semibold text-red-900 dark:text-red-100">
            {{ t('pages.repository.settings.errors.summary') }}
          </h3>
          <ul class="mt-2 list-disc space-y-1 ps-6">
            <li v-for="(error, index) in errors" :key="index">
              <a
                v-if="error.setting && editable.some((setting) => setting.key === error.setting)"
                :href="`#${fieldId(error.setting)}`"
                class="text-red-900 underline underline-offset-4 dark:text-red-100"
                @click.prevent="focusField(error.setting)"
              >
                {{
                  t('pages.repository.settings.errors.item', {
                    setting: labelOf(error.setting),
                    message: errorMessage(error),
                  })
                }}
              </a>
              <span v-else>
                <code v-if="error.setting" class="me-1">{{ error.setting }}</code>
                {{ errorMessage(error) }}
              </span>
            </li>
          </ul>
        </div>

        <div class="mt-6 space-y-6">
          <div v-for="setting in editable" :key="setting.key">
            <fieldset
              v-if="fieldKind(setting.expected!) === 'checkboxes'"
              :id="fieldId(setting.key)"
              tabindex="-1"
              :aria-describedby="describedBy(setting)"
            >
              <legend class="font-medium">{{ labelOf(setting.key) }}</legend>
              <p :id="hintId(setting.key)" class="text-sm text-slate-700 dark:text-slate-300">
                {{ hintOf(setting) }}
              </p>
              <div class="mt-2 flex flex-wrap gap-x-6">
                <label
                  v-for="choice in setting.expected?.values ?? []"
                  :key="choice"
                  class="flex min-h-11 items-center gap-2"
                >
                  <input
                    v-model="fields[setting.key]"
                    type="checkbox"
                    :value="choice"
                    class="h-5 w-5 accent-blue-700 dark:accent-blue-300"
                  />
                  {{ choice }}
                </label>
              </div>
            </fieldset>
            <template v-else>
              <label :for="fieldId(setting.key)" class="block font-medium">
                {{ labelOf(setting.key) }}
              </label>
              <p :id="hintId(setting.key)" class="text-sm text-slate-700 dark:text-slate-300">
                {{ hintOf(setting) }}
              </p>
              <select
                v-if="['choice', 'yesNo'].includes(fieldKind(setting.expected!))"
                :id="fieldId(setting.key)"
                v-model="fields[setting.key]"
                :aria-describedby="describedBy(setting)"
                :aria-invalid="errorOf(setting.key) ? true : undefined"
                class="mt-1 min-h-11 rounded-md border border-slate-500 bg-white px-2 dark:border-slate-400 dark:bg-slate-900"
              >
                <option value="">{{ t('pages.repository.settings.notSet') }}</option>
                <template v-if="fieldKind(setting.expected!) === 'yesNo'">
                  <option value="true">{{ t('common.yes') }}</option>
                  <option value="false">{{ t('common.no') }}</option>
                </template>
                <template v-else>
                  <option
                    v-for="choice in setting.expected?.values ?? []"
                    :key="choice"
                    :value="choice"
                  >
                    {{ choice }}
                  </option>
                </template>
              </select>
              <textarea
                v-else-if="['patterns', 'text'].includes(fieldKind(setting.expected!))"
                :id="fieldId(setting.key)"
                v-model="fields[setting.key]"
                :rows="fieldKind(setting.expected!) === 'text' ? 6 : 4"
                :aria-describedby="describedBy(setting)"
                :aria-invalid="errorOf(setting.key) ? true : undefined"
                class="mt-1 block w-full rounded-md border border-slate-500 bg-white px-2 py-1 font-mono text-sm dark:border-slate-400 dark:bg-slate-900"
              ></textarea>
              <input
                v-else
                :id="fieldId(setting.key)"
                v-model="fields[setting.key]"
                type="text"
                inputmode="numeric"
                autocomplete="off"
                :aria-describedby="describedBy(setting)"
                :aria-invalid="errorOf(setting.key) ? true : undefined"
                class="mt-1 min-h-11 w-40 rounded-md border border-slate-500 bg-white px-2 dark:border-slate-400 dark:bg-slate-900"
              />
            </template>
            <p
              v-if="setting.source === 'FILE'"
              :id="fileNoteId(setting.key)"
              class="mt-1 text-sm text-amber-900 dark:text-amber-200"
            >
              {{ t('pages.repository.settings.fileWins') }}
            </p>
            <p
              v-if="errorOf(setting.key)"
              :id="errorId(setting.key)"
              class="mt-1 text-sm font-medium text-red-800 dark:text-red-200"
            >
              {{ errorMessage(errorOf(setting.key)!) }}
            </p>
          </div>
        </div>

        <AppButton class="mt-8" type="submit" :aria-disabled="saving || undefined">
          {{ t(saving ? 'pages.repository.settings.saving' : 'pages.repository.settings.save') }}
        </AppButton>
      </form>
    </section>
  </template>
</template>
