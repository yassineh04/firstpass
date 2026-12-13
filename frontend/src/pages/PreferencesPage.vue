<script setup lang="ts">
import { useI18n } from 'vue-i18n'

import { useLocale } from '@/composables/useLocale'
import { SUPPORTED_LOCALES } from '@/i18n'
import { THEMES, usePreferencesStore } from '@/stores/preferences'

const { t } = useI18n()
const { locale, setLocale } = useLocale()
const preferences = usePreferencesStore()

const fieldset = 'rounded-md border border-slate-300 p-4 dark:border-slate-700'
const option = 'flex min-h-11 items-center gap-3'
</script>

<template>
  <h1 tabindex="-1" class="text-3xl font-bold tracking-tight">
    {{ t('pages.preferences.title') }}
  </h1>
  <p class="mt-4 max-w-prose text-slate-700 dark:text-slate-300">
    {{ t('pages.preferences.intro') }}
  </p>

  <!-- Native radio buttons: arrow keys move between the choices of a group. -->
  <div class="mt-8 grid max-w-md gap-6">
    <fieldset :class="fieldset">
      <legend class="px-1 font-semibold">{{ t('language.label') }}</legend>
      <label v-for="code in SUPPORTED_LOCALES" :key="code" :class="option">
        <input
          type="radio"
          name="language"
          class="h-5 w-5 accent-blue-700 dark:accent-blue-300"
          :value="code"
          :checked="locale === code"
          @change="setLocale(code)"
        />
        <!-- Each language name is written in that language (WCAG 3.1.2). -->
        <span :lang="code">{{ t(`language.names.${code}`) }}</span>
      </label>
    </fieldset>

    <fieldset :class="fieldset">
      <legend class="px-1 font-semibold">{{ t('pages.preferences.theme.legend') }}</legend>
      <label v-for="theme in THEMES" :key="theme" :class="option">
        <input
          type="radio"
          name="theme"
          class="h-5 w-5 accent-blue-700 dark:accent-blue-300"
          :value="theme"
          :checked="preferences.theme === theme"
          @change="preferences.setTheme(theme)"
        />
        <span>{{ t(`pages.preferences.theme.${theme}`) }}</span>
      </label>
    </fieldset>
  </div>
</template>
