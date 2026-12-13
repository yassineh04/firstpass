import { defineStore } from 'pinia'
import { computed, shallowRef } from 'vue'

export const THEMES = ['system', 'light', 'dark'] as const
export type Theme = (typeof THEMES)[number]

export const THEME_STORAGE_KEY = 'firstpass.theme'

export function isTheme(value: unknown): value is Theme {
  return typeof value === 'string' && (THEMES as readonly string[]).includes(value)
}

/** Reads the saved choice. Storage can be unavailable (private mode, blocked site data). */
function readSavedTheme(): Theme {
  try {
    const saved = window.localStorage.getItem(THEME_STORAGE_KEY)
    return isTheme(saved) ? saved : 'system'
  } catch {
    return 'system'
  }
}

function saveTheme(theme: Theme): void {
  try {
    if (theme === 'system') {
      window.localStorage.removeItem(THEME_STORAGE_KEY)
    } else {
      window.localStorage.setItem(THEME_STORAGE_KEY, theme)
    }
  } catch {
    // Storage unavailable: the choice only lasts for the current page view.
  }
}

/**
 * The reader's display choices, kept in this browser only: the API does not store them.
 * The language is the other one; vue-i18n holds it, through useLocale.
 */
export const usePreferencesStore = defineStore('preferences', () => {
  const chosen = shallowRef<Theme>(readSavedTheme())

  function setTheme(next: Theme) {
    chosen.value = next
    saveTheme(next)
  }

  return { theme: computed(() => chosen.value), setTheme }
})
