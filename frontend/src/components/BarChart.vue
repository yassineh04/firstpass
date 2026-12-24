<script setup lang="ts" generic="K extends string">
import { computed } from 'vue'

import type { Bar } from './barChart'

/**
 * Horizontal bars drawn with HTML and CSS, without a chart library, so they reflow at 320 pixels
 * and at 200 % zoom. Each row prints its label and value, and the bars share one scale: the
 * longest value fills the row. The `label` slot can draw a label, such as a severity badge.
 * ChartWithTable hides the drawing from screen readers and gives them a summary and a table.
 */
const props = defineProps<{ bars: Bar<K>[] }>()

defineSlots<{ label?: (props: { bar: Bar<K> }) => unknown }>()

const longest = computed(() => Math.max(0, ...props.bars.map((bar) => bar.value)))

/** The share of the row a bar fills: its value against the longest one. */
function width(bar: Bar<K>): string {
  return `${bar.value > 0 ? (bar.value / longest.value) * 100 : 0}%`
}
</script>

<template>
  <ul class="space-y-3">
    <!-- A fixed value column keeps one scale for every bar; the label goes on top when narrow. -->
    <li
      v-for="bar in bars"
      :key="bar.key"
      class="grid grid-cols-[1fr_4rem] items-center gap-x-3 gap-y-1 sm:grid-cols-[12rem_1fr_4rem]"
    >
      <span class="col-span-2 text-sm break-words sm:col-span-1">
        <slot name="label" :bar="bar">{{ bar.label }}</slot>
      </span>
      <span class="flex h-6 items-center border-s border-slate-400 dark:border-slate-500">
        <!-- Rounded at the value end only, square on the baseline. -->
        <span
          data-bar
          class="h-4 rounded-e bg-blue-700 dark:bg-blue-500"
          :class="{ 'min-w-0.5': bar.value > 0 }"
          :style="{ width: width(bar) }"
        />
      </span>
      <span class="text-end text-sm tabular-nums">{{ bar.text }}</span>
    </li>
  </ul>
</template>
