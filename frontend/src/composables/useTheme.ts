import { computed, watchEffect } from 'vue'

import { usePreferencesStore } from '@/stores/preferences'

import { useMediaQuery } from './useMediaQuery'

/**
 * Puts the `dark` class on the page when the reader chose the dark theme, or kept the system one
 * and the system is dark. Tailwind's `dark:` styles follow that class (see main.css).
 */
export function useTheme() {
  const preferences = usePreferencesStore()
  const systemIsDark = useMediaQuery('(prefers-color-scheme: dark)')
  const dark = computed(
    () => preferences.theme === 'dark' || (preferences.theme === 'system' && systemIsDark.value),
  )
  watchEffect(() => {
    document.documentElement.classList.toggle('dark', dark.value)
  })
}
