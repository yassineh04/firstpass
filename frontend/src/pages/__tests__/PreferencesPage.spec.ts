import { afterEach, describe, expect, it, vi } from 'vitest'

import { LOCALE_STORAGE_KEY } from '@/i18n'
import { THEME_STORAGE_KEY } from '@/stores/preferences'

import { mountApp } from '../../__tests__/mountApp'
import { signIn } from '../../__tests__/signIn'

async function openPreferences() {
  return mountApp('/settings', 'en', () => signIn())
}

describe('PreferencesPage', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    window.localStorage.clear()
    document.documentElement.classList.remove('dark')
    document.body.innerHTML = ''
  })

  it('groups each choice under its legend, with the current one selected', async () => {
    const { wrapper } = await openPreferences()

    expect(wrapper.get('h1').text()).toBe('Preferences')
    expect(wrapper.findAll('legend').map((legend) => legend.text())).toEqual(['Language', 'Theme'])
    expect(
      wrapper
        .findAll('input[name="theme"]')
        .map((input) => [input.attributes('value'), (input.element as HTMLInputElement).checked]),
    ).toEqual([
      ['system', true],
      ['light', false],
      ['dark', false],
    ])
    expect(wrapper.get('input[name="language"][value="en"]').element).toHaveProperty(
      'checked',
      true,
    )
  })

  it('applies a theme at once and remembers it', async () => {
    const { wrapper } = await openPreferences()

    await wrapper.get('input[name="theme"][value="dark"]').setValue(true)

    expect(document.documentElement.classList.contains('dark')).toBe(true)
    expect(window.localStorage.getItem(THEME_STORAGE_KEY)).toBe('dark')
  })

  it('switches the language at once and remembers it', async () => {
    const { wrapper } = await openPreferences()

    await wrapper.get('input[name="language"][value="fr"]').setValue(true)

    expect(wrapper.get('h1').text()).toBe('Préférences')
    expect(document.documentElement.lang).toBe('fr')
    expect(window.localStorage.getItem(LOCALE_STORAGE_KEY)).toBe('fr')
  })
})
