<script setup lang="ts">
import { computed, useId, useTemplateRef } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'

import type { AppTab } from './tabs'

/**
 * Tabs with manual activation (ARIA Tabs pattern): the arrow keys, Home and End move the focus
 * between the tabs, and Enter or Space opens the focused one. Each tab is a link to its own route,
 * so a tab can be bookmarked and the browser's Back button works; the panel shows the child route.
 */
const props = defineProps<{
  /** Names the list of tabs for screen readers. */
  label: string
  tabs: AppTab[]
}>()

const route = useRoute()
const router = useRouter()
const prefix = useId()
const panelId = `${prefix}-panel`
const list = useTemplateRef<HTMLElement>('list')

const tabId = (index: number) => `${prefix}-tab-${index}`
const selected = computed(() =>
  Math.max(
    0,
    props.tabs.findIndex((tab) => tab.name === route.name),
  ),
)

function focusTab(index: number) {
  list.value?.querySelectorAll<HTMLElement>('[role="tab"]')[index]?.focus()
}

function onKeydown(event: KeyboardEvent, index: number) {
  const last = props.tabs.length - 1
  const moves: Record<string, number> = {
    ArrowRight: index === last ? 0 : index + 1,
    ArrowLeft: index === 0 ? last : index - 1,
    Home: 0,
    End: last,
  }
  const target = moves[event.key]
  if (target !== undefined) {
    event.preventDefault()
    focusTab(target)
  } else if (event.key === ' ') {
    // Enter already follows the link; Space does not on a link, so it is handled here.
    event.preventDefault()
    const tab = props.tabs[index]
    if (tab) {
      void router.push(tab.to)
    }
  }
}
</script>

<template>
  <div>
    <div
      ref="list"
      role="tablist"
      :aria-label="label"
      class="flex flex-wrap gap-1 border-b border-slate-300 dark:border-slate-700"
    >
      <RouterLink
        v-for="(tab, index) in tabs"
        :key="tab.name"
        v-slot="{ href, navigate }"
        :to="tab.to"
        custom
      >
        <a
          :id="tabId(index)"
          :href="href"
          role="tab"
          :aria-selected="index === selected"
          :aria-controls="panelId"
          :tabindex="index === selected ? 0 : -1"
          class="-mb-px inline-flex min-h-11 items-center border-b-4 px-4 font-medium"
          :class="
            index === selected
              ? 'border-blue-700 text-blue-800 dark:border-blue-300 dark:text-blue-200'
              : 'border-transparent text-slate-700 hover:border-slate-400 dark:text-slate-300'
          "
          @click="navigate"
          @keydown="onKeydown($event, index)"
        >
          {{ tab.label }}
        </a>
      </RouterLink>
    </div>
    <div :id="panelId" role="tabpanel" :aria-labelledby="tabId(selected)" tabindex="0" class="pt-6">
      <slot />
    </div>
  </div>
</template>
