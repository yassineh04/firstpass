<script setup lang="ts">
import { useI18n } from 'vue-i18n'

import type { Severity } from '@/api/types'

/** A severity shown by its word and a shape of its own, never by colour alone (WCAG 1.4.1). */
defineProps<{ severity: Severity }>()

const { t } = useI18n()

const styles: Record<Severity, string> = {
  CRITICAL:
    'border-red-700 bg-red-50 text-red-900 dark:border-red-400 dark:bg-red-950 dark:text-red-100',
  MAJOR:
    'border-orange-700 bg-orange-50 text-orange-900 dark:border-orange-400 dark:bg-orange-950 dark:text-orange-100',
  MINOR:
    'border-yellow-700 bg-yellow-50 text-yellow-900 dark:border-yellow-400 dark:bg-yellow-950 dark:text-yellow-100',
  NIT: 'border-slate-500 bg-slate-50 text-slate-800 dark:border-slate-400 dark:bg-slate-900 dark:text-slate-100',
}
</script>

<template>
  <span
    class="inline-flex items-center gap-1.5 rounded-full border px-2.5 py-0.5 text-sm font-semibold"
    :class="styles[severity]"
  >
    <svg aria-hidden="true" viewBox="0 0 16 16" class="h-4 w-4 fill-current">
      <!-- Octagon, triangle, circle and diamond: each severity keeps its shape in any colour. -->
      <polygon v-if="severity === 'CRITICAL'" points="5,1 11,1 15,5 15,11 11,15 5,15 1,11 1,5" />
      <polygon v-else-if="severity === 'MAJOR'" points="8,1 15,14 1,14" />
      <circle v-else-if="severity === 'MINOR'" cx="8" cy="8" r="6" />
      <polygon v-else points="8,3 13,8 8,13 3,8" />
    </svg>
    {{ t(`severity.${severity}`) }}
  </span>
</template>
