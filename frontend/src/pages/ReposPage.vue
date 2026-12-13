<script setup lang="ts">
import { useI18n } from 'vue-i18n'

import { useAuthStore } from '@/stores/auth'

const { t } = useI18n()
const auth = useAuthStore()
</script>

<template>
  <h1 tabindex="-1" class="text-3xl font-bold tracking-tight">{{ t('pages.repos.title') }}</h1>
  <p v-if="auth.user" class="mt-4 text-slate-700 dark:text-slate-300">
    {{ t('auth.signedInAs', { login: auth.user.login }) }}
  </p>
  <p class="mt-2 max-w-prose text-slate-700 dark:text-slate-300">{{ t('pages.repos.upcoming') }}</p>
</template>
