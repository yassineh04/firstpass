import { describe, expect, it } from 'vitest'

import { errorMessageKey, KNOWN_CODES } from '@/api/errors'
import en from '@/i18n/locales/en.json'

describe('errorMessageKey', () => {
  it('gives each known code its own message', () => {
    expect(errorMessageKey('invalid_state')).toBe('errors.invalid_state')
  })

  it('gives the generic message to a code it does not know', () => {
    expect(errorMessageKey('something_new')).toBe('errors.unknown_error')
  })

  it('has a translation for every known code', () => {
    const messages: Record<string, string> = en.errors
    expect(KNOWN_CODES.filter((code) => !messages[code])).toEqual([])
  })
})
