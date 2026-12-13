<script setup lang="ts">
/**
 * The outcome of an action, such as a saved change. The live region is always there, so screen
 * readers read each new message without moving the focus (WCAG 4.1.3). A message stays until it is
 * dismissed: there is no time limit to read it (WCAG 2.2.1).
 */
withDefaults(
  defineProps<{
    message?: string | null
    tone?: 'success' | 'error'
    dismissLabel: string
  }>(),
  { message: null, tone: 'success' },
)

const emit = defineEmits<{ dismiss: [] }>()
</script>

<template>
  <div role="status" aria-live="polite" aria-atomic="true">
    <div
      v-if="message"
      class="flex flex-wrap items-center justify-between gap-3 rounded-md border p-4"
      :class="
        tone === 'error'
          ? 'border-red-700 bg-red-50 text-red-900 dark:border-red-400 dark:bg-red-950 dark:text-red-100'
          : 'border-green-700 bg-green-50 text-green-900 dark:border-green-400 dark:bg-green-950 dark:text-green-100'
      "
    >
      <p>{{ message }}</p>
      <button
        type="button"
        class="min-h-11 rounded-md px-3 text-sm font-semibold underline underline-offset-4"
        @click="emit('dismiss')"
      >
        {{ dismissLabel }}
      </button>
    </div>
  </div>
</template>
