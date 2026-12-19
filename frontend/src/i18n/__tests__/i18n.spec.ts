import { afterEach, describe, expect, it, vi } from 'vitest'

import type { Review } from '@/api/types'
import { detectInitialLocale, LOCALE_STORAGE_KEY, readSavedLocale } from '@/i18n'
import en from '@/i18n/locales/en.json'
import fr from '@/i18n/locales/fr.json'

type Messages = { [key: string]: string | Messages }

/** Every value the API can send: type-checking fails when the contract adds one that is not listed. */
const reviewStatuses: Record<Review['status'], true> = {
  PUBLISHED: true,
  NOTHING_NEW: true,
  PUBLISH_REJECTED: true,
  UNAVAILABLE: true,
  QUOTA_REACHED: true,
  OUTDATED: true,
}
const reviewTriggers: Record<Review['trigger'], true> = {
  OPENED: true,
  REOPENED: true,
  READY_FOR_REVIEW: true,
  SYNCHRONIZE: true,
  COMMAND: true,
}

function flatten(messages: Messages, prefix = ''): Record<string, string> {
  return Object.entries(messages).reduce<Record<string, string>>((flat, [key, value]) => {
    const path = prefix ? `${prefix}.${key}` : key
    return typeof value === 'string'
      ? { ...flat, [path]: value }
      : { ...flat, ...flatten(value, path) }
  }, {})
}

describe('translation files', () => {
  it('have exactly the same keys in English and French', () => {
    expect(Object.keys(flatten(fr)).sort()).toEqual(Object.keys(flatten(en)).sort())
  })

  it.each([
    ['en', en],
    ['fr', fr],
  ])('%s has no empty message', (_locale, messages) => {
    const empty = Object.entries(flatten(messages))
      .filter(([, value]) => value.trim() === '')
      .map(([key]) => key)

    expect(empty).toEqual([])
  })

  it.each([
    ['en', en],
    ['fr', fr],
  ])('%s names every review status and trigger the API can send', (_locale, messages) => {
    const flat = flatten(messages)
    const keys = [
      ...Object.keys(reviewStatuses).map((status) => `reviewStatus.${status}`),
      ...Object.keys(reviewTriggers).map((trigger) => `reviewTrigger.${trigger}`),
    ]

    expect(keys.filter((key) => !(key in flat))).toEqual([])
  })
})

describe('detectInitialLocale', () => {
  afterEach(() => {
    vi.restoreAllMocks()
    window.localStorage.clear()
  })

  it('prefers the saved choice', () => {
    window.localStorage.setItem(LOCALE_STORAGE_KEY, 'fr')

    expect(detectInitialLocale()).toBe('fr')
  })

  it('ignores an unsupported saved value', () => {
    window.localStorage.setItem(LOCALE_STORAGE_KEY, 'de')

    expect(readSavedLocale()).toBeNull()
  })

  it('falls back to the first supported browser language', () => {
    vi.spyOn(Navigator.prototype, 'languages', 'get').mockReturnValue(['de-DE', 'fr-CA', 'en'])

    expect(detectInitialLocale()).toBe('fr')
  })

  it('uses English when no browser language is supported', () => {
    vi.spyOn(Navigator.prototype, 'languages', 'get').mockReturnValue(['de-DE'])

    expect(detectInitialLocale()).toBe('en')
  })

  it('still works when the browser storage is unavailable', () => {
    vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => {
      throw new Error('storage blocked')
    })
    vi.spyOn(Navigator.prototype, 'languages', 'get').mockReturnValue(['fr'])

    expect(detectInitialLocale()).toBe('fr')
  })
})
