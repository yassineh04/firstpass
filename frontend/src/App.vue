<script setup lang="ts">
import { useTemplateRef, watchEffect } from 'vue'
import { useI18n } from 'vue-i18n'
import { RouterLink, RouterView, useRoute } from 'vue-router'

import SiteHeader from '@/components/SiteHeader.vue'
import { useAnnouncer } from '@/composables/useAnnouncer'
import { useFocusOnRouteChange } from '@/composables/useFocusOnRouteChange'
import { useTheme } from '@/composables/useTheme'

const { t, locale } = useI18n()
const route = useRoute()
const main = useTemplateRef<HTMLElement>('main')
const { message } = useAnnouncer()

// Keep the page language and the tab title in sync with the chosen locale (WCAG 3.1.1, 2.4.2).
watchEffect(() => {
  document.documentElement.lang = locale.value
  const titleKey = route.meta.titleKey
  document.title = titleKey ? `${t(titleKey)} · ${t('app.name')}` : t('app.name')
})

useFocusOnRouteChange(main)
useTheme()

// The URL hash belongs to the router, so the skip link moves focus itself.
function skipToContent() {
  main.value?.focus()
}
</script>

<template>
  <div
    class="flex min-h-screen flex-col bg-white text-slate-900 dark:bg-slate-950 dark:text-slate-100"
  >
    <a
      href="#main-content"
      class="sr-only focus:not-sr-only focus:absolute focus:top-4 focus:left-4 focus:z-50 focus:rounded-md focus:bg-white focus:px-4 focus:py-2 focus:text-blue-800 focus:shadow-lg dark:focus:bg-slate-900 dark:focus:text-blue-200"
      @click.prevent="skipToContent"
    >
      {{ t('a11y.skipToContent') }}
    </a>

    <SiteHeader />

    <main
      id="main-content"
      ref="main"
      tabindex="-1"
      class="mx-auto w-full max-w-5xl flex-1 px-4 py-8 focus:outline-none"
    >
      <RouterView />
    </main>

    <footer class="border-t border-slate-200 dark:border-slate-800">
      <div
        class="mx-auto flex max-w-5xl flex-wrap items-center justify-between gap-4 px-4 py-4 text-sm text-slate-700 dark:text-slate-300"
      >
        <p>{{ t('footer.tagline') }}</p>
        <RouterLink to="/how-it-works" class="underline underline-offset-4">
          {{ t('nav.howItWorks') }}
        </RouterLink>
      </div>
    </footer>

    <!-- Page changes are read here by screen readers (design 12). -->
    <div class="sr-only" role="status" aria-live="polite" aria-atomic="true">{{ message }}</div>
  </div>
</template>
