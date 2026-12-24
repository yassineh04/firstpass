<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { RouterLink, RouterView, useRoute } from 'vue-router'

import AppTabs from '@/components/AppTabs.vue'
import type { AppTab } from '@/components/tabs'
import { useReposStore } from '@/stores/repos'

const { t } = useI18n()
const route = useRoute()
const repos = useReposStore()

// The tabs load the repository with their data; until then, the page has a generic title.
const repository = computed(() => repos.find(Number(route.params.repoId)))

const tabs = computed<AppTab[]>(() => {
  const params = { repoId: route.params.repoId }
  return [
    {
      name: 'repository-reviews',
      label: t('pages.repository.tabs.reviews'),
      to: { name: 'repository-reviews', params },
    },
    {
      name: 'repository-settings',
      label: t('pages.repository.tabs.settings'),
      to: { name: 'repository-settings', params },
    },
    {
      name: 'repository-metrics',
      label: t('pages.repository.tabs.metrics'),
      to: { name: 'repository-metrics', params },
    },
  ]
})
</script>

<template>
  <p>
    <RouterLink to="/repos" class="text-sm underline underline-offset-4">
      {{ t('pages.repository.back') }}
    </RouterLink>
  </p>
  <h1 tabindex="-1" class="mt-4 text-3xl font-bold tracking-tight break-all">
    {{ repository?.fullName ?? t('pages.repository.title') }}
  </h1>
  <p v-if="repository" class="mt-2 text-slate-700 dark:text-slate-300">
    {{
      t('pages.repository.summary', {
        visibility: t(
          repository.private ? 'pages.repos.visibility.private' : 'pages.repos.visibility.public',
        ),
        reviews: t(
          repository.enabled ? 'pages.repository.reviewsOn' : 'pages.repository.reviewsOff',
        ),
        access: t(`pages.repos.permissions.${repository.permission}`),
      })
    }}
  </p>

  <AppTabs class="mt-6" :label="t('pages.repository.tabs.label')" :tabs="tabs">
    <RouterView />
  </AppTabs>
</template>
