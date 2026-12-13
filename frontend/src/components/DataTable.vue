<script setup lang="ts" generic="Row">
import { useMediaQuery } from '@/composables/useMediaQuery'

import type { DataColumn } from './dataTable'

/**
 * Rows of data: a real table from 640 pixels wide, a list of cards below, so nothing scrolls
 * sideways at 320 pixels or at 200 % zoom. One slot per column draws its cells; the
 * first column names the row.
 */
defineProps<{
  /** Says what the rows are; read by screen readers in both layouts. */
  caption: string
  columns: DataColumn[]
  rows: Row[]
  rowKey: (row: Row) => string | number
}>()

defineSlots<Record<string, (props: { row: Row }) => unknown>>()

// 40rem is Tailwind's sm breakpoint; rem keeps it right when the reader zooms or enlarges text.
const wide = useMediaQuery('(min-width: 40rem)')
</script>

<template>
  <table v-if="wide" class="w-full border-collapse text-left text-sm">
    <caption class="sr-only">
      {{
        caption
      }}
    </caption>
    <thead>
      <tr class="border-b border-slate-300 dark:border-slate-700">
        <th v-for="column in columns" :key="column.key" scope="col" class="px-3 py-2 font-semibold">
          {{ column.label }}
        </th>
      </tr>
    </thead>
    <tbody>
      <tr
        v-for="row in rows"
        :key="rowKey(row)"
        class="border-b border-slate-200 align-top dark:border-slate-800"
      >
        <template v-for="(column, index) in columns" :key="column.key">
          <th v-if="index === 0" scope="row" class="px-3 py-3 font-medium">
            <slot :name="column.key" :row="row" />
          </th>
          <td v-else class="px-3 py-3"><slot :name="column.key" :row="row" /></td>
        </template>
      </tr>
    </tbody>
  </table>
  <ul v-else :aria-label="caption" class="space-y-4">
    <li
      v-for="row in rows"
      :key="rowKey(row)"
      class="rounded-md border border-slate-300 p-4 dark:border-slate-700"
    >
      <dl class="space-y-3">
        <div v-for="column in columns" :key="column.key">
          <dt class="text-sm font-medium text-slate-700 dark:text-slate-300">{{ column.label }}</dt>
          <dd class="mt-1"><slot :name="column.key" :row="row" /></dd>
        </div>
      </dl>
    </li>
  </ul>
</template>
