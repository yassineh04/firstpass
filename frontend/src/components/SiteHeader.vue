<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import { RouterLink, useRouter } from 'vue-router'

import AppButton from '@/components/AppButton.vue'
import LanguageSwitcher from '@/components/LanguageSwitcher.vue'
import { useAuthStore } from '@/stores/auth'

const { t } = useI18n()
const auth = useAuthStore()
const router = useRouter()

async function signOut() {
  await auth.signOut()
  await router.push('/')
}
</script>

<template>
  <header class="border-b border-slate-200 dark:border-slate-800">
    <div class="mx-auto flex max-w-5xl flex-wrap items-center justify-between gap-4 px-4 py-3">
      <div class="flex flex-wrap items-center gap-x-6 gap-y-2">
        <RouterLink to="/" class="text-lg font-semibold">{{ t('app.name') }}</RouterLink>
        <nav :aria-label="t('nav.label')">
          <ul class="flex flex-wrap gap-x-4 gap-y-2 text-sm">
            <li>
              <RouterLink
                to="/how-it-works"
                class="underline-offset-4 hover:underline aria-[current=page]:font-semibold aria-[current=page]:underline"
              >
                {{ t('nav.howItWorks') }}
              </RouterLink>
            </li>
            <li v-if="auth.user">
              <RouterLink
                to="/repos"
                class="underline-offset-4 hover:underline aria-[current=page]:font-semibold aria-[current=page]:underline"
              >
                {{ t('nav.repos') }}
              </RouterLink>
            </li>
          </ul>
        </nav>
      </div>
      <div class="flex flex-wrap items-center gap-4">
        <LanguageSwitcher />
        <template v-if="auth.user">
          <span class="text-sm">{{ t('auth.signedInAs', { login: auth.user.login }) }}</span>
          <AppButton variant="secondary" @click="signOut">{{ t('auth.signOut') }}</AppButton>
        </template>
        <AppButton v-else variant="secondary" @click="auth.startSignIn()">
          {{ t('auth.signIn') }}
        </AppButton>
      </div>
    </div>
  </header>
</template>
