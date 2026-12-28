<script setup lang="ts">
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

/** Each section: its heading, its list and the paragraphs after it, as translation keys. */
const sections = [
  {
    id: 'sent',
    items: ['diff', 'pullRequest', 'instructions'],
    notes: ['secrets', 'neverSent'],
  },
  {
    id: 'providers',
    items: ['gemini', 'groq'],
    notes: ['geminiTerms', 'groqTerms', 'consent'],
  },
  {
    id: 'kept',
    items: [
      'reviews',
      'findings',
      'feedback',
      'repositories',
      'settings',
      'counts',
      'metrics',
      'sessions',
    ],
    notes: ['never', 'deletion'],
  },
  {
    id: 'limits',
    items: ['mistakes', 'context', 'quota', 'size'],
    notes: [],
  },
  {
    id: 'control',
    items: ['commentOnly', 'suggestions', 'signed', 'settings', 'commands'],
    notes: [],
  },
] as const
</script>

<template>
  <h1 tabindex="-1" class="text-3xl font-bold tracking-tight">{{ t('pages.howItWorks.title') }}</h1>
  <p class="mt-4 max-w-prose text-lg text-slate-700 dark:text-slate-300">
    {{ t('pages.howItWorks.intro') }}
  </p>
  <section
    v-for="section in sections"
    :key="section.id"
    :aria-labelledby="`how-${section.id}`"
    class="mt-10 max-w-prose"
  >
    <h2 :id="`how-${section.id}`" class="text-2xl font-semibold">
      {{ t(`pages.howItWorks.${section.id}.heading`) }}
    </h2>
    <ul class="mt-4 list-disc space-y-2 pl-6 text-slate-700 dark:text-slate-300">
      <li v-for="item in section.items" :key="item">
        {{ t(`pages.howItWorks.${section.id}.items.${item}`) }}
      </li>
    </ul>
    <p v-for="note in section.notes" :key="note" class="mt-4 text-slate-700 dark:text-slate-300">
      {{ t(`pages.howItWorks.${section.id}.${note}`) }}
    </p>
  </section>
</template>
