import { describe, expect, it } from 'vitest'

import {
  formatDate,
  formatDateTime,
  formatDayRange,
  formatNumber,
  formatPercent,
  formatSeconds,
} from '@/format'

/** Intl puts thin and no-break spaces around ranges and before units; tests read plain spaces. */
const plain = (text: string) => text.replace(/\s/g, ' ')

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

  it('writes a span of UTC days short, with the year only when it changes', () => {
    expect(plain(formatDayRange('2026-12-17', '2026-12-23', 'en'))).toBe('Dec 17 – 23')
    expect(plain(formatDayRange('2026-11-26', '2026-12-02', 'fr'))).toBe('26 nov. – 2 déc.')
    expect(plain(formatDayRange('2026-12-28', '2027-01-03', 'en'))).toBe(
      'Dec 28, 2026 – Jan 3, 2027',
    )
  })

  it('writes a share as a whole percentage', () => {
    expect(formatPercent(2 / 3, 'en')).toBe('67%')
    expect(plain(formatPercent(2 / 3, 'fr'))).toBe('67 %')
  })

  it('writes a duration in seconds with at most one decimal', () => {
    expect(formatSeconds(41_300, 'en')).toBe('41.3')
    expect(formatSeconds(38_250, 'fr')).toBe('38,3')
    expect(formatSeconds(12_000, 'en')).toBe('12')
  })
})
