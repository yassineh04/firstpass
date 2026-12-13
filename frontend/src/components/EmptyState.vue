<script setup lang="ts">
/** Nothing to show yet, said in words, with an optional next step in the default slot. */
defineProps<{
  title: string
  message?: string
}>()
</script>

<template>
  <div
    class="rounded-md border border-dashed border-slate-400 p-6 text-slate-800 dark:border-slate-600 dark:text-slate-200"
  >
    <p class="font-semibold">{{ title }}</p>
    <p v-if="message" class="mt-2 max-w-prose">{{ message }}</p>
    <div v-if="$slots.default" class="mt-4 flex flex-wrap gap-3">
      <slot />
    </div>
  </div>
</template>
