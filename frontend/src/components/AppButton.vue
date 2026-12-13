<script setup lang="ts">
import { computed } from 'vue'
import { RouterLink, type RouteLocationRaw } from 'vue-router'

/**
 * A button, or a link that looks like one: `to` for a dashboard page, `href` for another site.
 * The element stays the native one, so the keyboard and screen readers treat it as expected.
 */
const props = withDefaults(
  defineProps<{
    variant?: 'primary' | 'secondary'
    to?: RouteLocationRaw
    href?: string
    type?: 'button' | 'submit'
  }>(),
  { variant: 'primary', to: undefined, href: undefined, type: 'button' },
)

const classes = computed(() => [
  'inline-flex min-h-11 items-center justify-center rounded-md px-4 py-2 text-sm font-semibold',
  'transition-colors disabled:cursor-not-allowed disabled:opacity-60',
  props.variant === 'primary'
    ? 'bg-blue-700 text-white hover:bg-blue-800 dark:bg-blue-300 dark:text-slate-950 dark:hover:bg-blue-200'
    : 'border border-slate-500 bg-white text-slate-900 hover:bg-slate-100 dark:border-slate-400 dark:bg-slate-900 dark:text-slate-100 dark:hover:bg-slate-800',
])
</script>

<template>
  <RouterLink v-if="to" :to="to" :class="classes"><slot /></RouterLink>
  <a v-else-if="href" :href="href" :class="classes"><slot /></a>
  <button v-else :type="type" :class="classes"><slot /></button>
</template>
