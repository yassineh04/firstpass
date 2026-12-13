<script setup lang="ts">
import AppButton from './AppButton.vue'

/** A failure explained in words, announced at once, with a way to try again. */
defineProps<{
  message: string
  retryLabel: string
}>()

const emit = defineEmits<{ retry: [] }>()
</script>

<template>
  <div
    role="alert"
    class="rounded-md border border-red-700 bg-red-50 p-4 text-red-900 dark:border-red-400 dark:bg-red-950 dark:text-red-100"
  >
    <p>{{ message }}</p>
    <AppButton class="mt-4" variant="secondary" @click="emit('retry')">{{ retryLabel }}</AppButton>
  </div>
</template>
