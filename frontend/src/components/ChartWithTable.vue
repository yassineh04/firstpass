<script setup lang="ts">
import { useId } from 'vue'
import { useI18n } from 'vue-i18n'

/**
 * A chart with its text equivalents: a heading, a summary of what the chart shows, and the same
 * data as a table behind a disclosure. The drawing is hidden from screen readers, which get the
 * summary and the table instead (WCAG 1.1.1 and 1.3.1).
 */
defineProps<{
  title: string
  summary: string
}>()

defineSlots<{
  /** The drawing; it should hold nothing to focus, since screen readers skip it. */
  chart: () => unknown
  /** The same data as a table. */
  table: () => unknown
}>()

const { t } = useI18n()
const headingId = useId()
</script>

<template>
  <section
    :aria-labelledby="headingId"
    class="rounded-lg border border-slate-300 p-4 dark:border-slate-700"
  >
    <h3 :id="headingId" class="text-lg font-semibold">{{ title }}</h3>
    <p class="mt-1 max-w-prose text-slate-700 dark:text-slate-300">{{ summary }}</p>
    <div class="mt-4" aria-hidden="true">
      <slot name="chart" />
    </div>
    <details class="mt-4">
      <summary class="cursor-pointer py-2.5 text-sm font-semibold underline underline-offset-4">
        {{ t('charts.showTable', { title }) }}
      </summary>
      <div class="mt-2">
        <slot name="table" />
      </div>
    </details>
  </section>
</template>
