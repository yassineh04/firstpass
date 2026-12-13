import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

import { THEME_STORAGE_KEY, usePreferencesStore } from '@/stores/preferences'

describe('preferences store', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
  })

  afterEach(() => {
    vi.restoreAllMocks()
    window.localStorage.clear()
  })

  it('follows the system theme until the reader chooses one', () => {
    expect(usePreferencesStore().theme).toBe('system')
  })

  it('starts with the theme saved in this browser', () => {
    window.localStorage.setItem(THEME_STORAGE_KEY, 'dark')

    expect(usePreferencesStore().theme).toBe('dark')
  })

  it('ignores a saved value it does not know', () => {
    window.localStorage.setItem(THEME_STORAGE_KEY, 'sepia')

    expect(usePreferencesStore().theme).toBe('system')
  })

  it('remembers a chosen theme, and forgets it when the reader goes back to the system one', () => {
    const preferences = usePreferencesStore()

    preferences.setTheme('light')
    expect(preferences.theme).toBe('light')
    expect(window.localStorage.getItem(THEME_STORAGE_KEY)).toBe('light')

    preferences.setTheme('system')
    expect(preferences.theme).toBe('system')
    expect(window.localStorage.getItem(THEME_STORAGE_KEY)).toBeNull()
  })

  it('still works when the browser storage is unavailable', () => {
    vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => {
      throw new Error('storage blocked')
    })
    vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => {
      throw new Error('storage blocked')
    })
    const preferences = usePreferencesStore()

    preferences.setTheme('dark')

    expect(preferences.theme).toBe('dark')
  })
})
