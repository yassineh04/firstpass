<script setup lang="ts">
/** Placeholder lines while content loads; screen readers hear the label instead of the shapes. */
withDefaults(defineProps<{ label: string; lines?: number }>(), { lines: 3 })
</script>

<template>
  <div role="status">
    <span class="sr-only">{{ label }}</span>
    <div aria-hidden="true" class="space-y-3">
      <div
        v-for="line in lines"
        :key="line"
        class="h-4 animate-pulse rounded bg-slate-200 dark:bg-slate-800"
        :class="line === lines ? 'w-2/3' : 'w-full'"
      ></div>
    </div>
  </div>
</template>
