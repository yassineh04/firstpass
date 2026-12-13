import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { defineComponent, nextTick, type Ref } from 'vue'

import { useMediaQuery } from '@/composables/useMediaQuery'
import { useTheme } from '@/composables/useTheme'
import { usePreferencesStore } from '@/stores/preferences'

/** A matchMedia whose answer the test changes, as when the system switches to dark mode. */
function fakeMatchMedia(initial: boolean) {
  let matches = initial
  const listeners = new Set<(event: { matches: boolean }) => void>()
  const matchMedia = vi.fn((query: string) => ({
    get matches() {
      return matches
    },
    media: query,
    addEventListener: (_type: string, listener: (event: { matches: boolean }) => void) =>
      listeners.add(listener),
    removeEventListener: (_type: string, listener: (event: { matches: boolean }) => void) =>
      listeners.delete(listener),
  }))
  function change(next: boolean) {
    matches = next
    listeners.forEach((listener) => listener({ matches: next }))
  }
  return { matchMedia, change, listeners }
}

/** Runs `setup` inside a mounted component, as a page would. */
function mountWithSetup(setup: () => void) {
  const pinia = createPinia()
  setActivePinia(pinia)
  return mount(
    defineComponent({
      setup() {
        setup()
        return {}
      },
      template: '<div />',
    }),
    { global: { plugins: [pinia] } },
  )
}

function mountQuery(query: string) {
  let matches: Readonly<Ref<boolean>> | undefined
  const wrapper = mountWithSetup(() => {
    matches = useMediaQuery(query)
  })
  return { wrapper, matches: () => matches?.value }
}

describe('useMediaQuery', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('says whether the query matches, and follows its changes until the component goes', () => {
    const media = fakeMatchMedia(false)
    vi.stubGlobal('matchMedia', media.matchMedia)
    const { wrapper, matches } = mountQuery('(min-width: 40rem)')

    expect(matches()).toBe(false)
    media.change(true)
    expect(matches()).toBe(true)

    wrapper.unmount()
    expect(media.listeners.size).toBe(0)
  })

  it('answers false where the browser cannot tell', () => {
    vi.stubGlobal('matchMedia', undefined)
    const { matches } = mountQuery('(min-width: 40rem)')

    expect(matches()).toBe(false)
  })
})

describe('useTheme', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    window.localStorage.clear()
    document.documentElement.classList.remove('dark')
  })

  function isDark() {
    return document.documentElement.classList.contains('dark')
  }

  it('follows the system until the reader chooses, then keeps the choice', async () => {
    const media = fakeMatchMedia(true)
    vi.stubGlobal('matchMedia', media.matchMedia)
    mountWithSetup(useTheme)
    const preferences = usePreferencesStore()

    expect(isDark()).toBe(true)
    media.change(false)
    await nextTick()
    expect(isDark()).toBe(false)

    preferences.setTheme('dark')
    await nextTick()
    expect(isDark()).toBe(true)

    media.change(true)
    preferences.setTheme('light')
    await nextTick()
    expect(isDark()).toBe(false)
  })
})
