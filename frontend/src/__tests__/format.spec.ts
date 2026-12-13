import { describe, expect, it } from 'vitest'

import { formatDate, formatDateTime, formatNumber } from '@/format'

describe('format', () => {
  const instant = '2026-12-13T00:00:00Z'

  it('writes a date and time in the language and time zone of the reader', () => {
    expect(formatDateTime(instant, 'en', 'UTC')).toBe('Dec 13, 2026, 12:00 AM')
    expect(formatDateTime(instant, 'fr', 'America/Toronto')).toBe('12 déc. 2026, 19:00')
  })

  it('writes a date alone', () => {
    expect(formatDate(instant, 'en', 'UTC')).toBe('Dec 13, 2026')
    expect(formatDate(instant, 'fr', 'UTC')).toBe('13 déc. 2026')
  })

  it('writes numbers the way each language does', () => {
    expect(formatNumber(12345, 'en')).toBe('12,345')
    // French groups thousands with a narrow no-break space.
    expect(formatNumber(12345, 'fr')).toBe('12 345')
  })
})
