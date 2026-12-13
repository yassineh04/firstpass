<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import { RouterLink } from 'vue-router'

import AppButton from '@/components/AppButton.vue'
import { config } from '@/config'
import { useAuthStore } from '@/stores/auth'

const { t } = useI18n()
const auth = useAuthStore()
</script>

<template>
  <h1 tabindex="-1" class="text-3xl font-bold tracking-tight">{{ t('pages.home.title') }}</h1>
  <p class="mt-4 max-w-prose text-lg text-slate-700 dark:text-slate-300">
    {{ t('pages.home.intro') }}
  </p>
  <div class="mt-8 flex flex-wrap gap-4">
    <AppButton v-if="config.installUrl" :href="config.installUrl">
      {{ t('pages.home.install') }}
    </AppButton>
    <AppButton v-if="auth.user" to="/repos" variant="secondary">
      {{ t('pages.home.openRepos') }}
    </AppButton>
    <AppButton v-else variant="secondary" @click="auth.startSignIn()">
      {{ t('auth.signIn') }}
    </AppButton>
  </div>
  <p class="mt-8">
    <RouterLink
      to="/how-it-works"
      class="font-medium text-blue-800 underline underline-offset-4 dark:text-blue-300"
    >
      {{ t('pages.home.transparency') }}
    </RouterLink>
  </p>
</template>
