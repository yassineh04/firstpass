import { describe, expect, it } from 'vitest'

import type { MetricsDay } from '@/api/types'
import { acceptanceRate, averageMs, largestFirst, weeksOf } from '@/metrics'

/** A day of the series the API sends, oldest first, with no activity unless given. */
function day(date: string, counts: Partial<Omit<MetricsDay, 'day'>> = {}): MetricsDay {
  return {
    day: date,
    reviews: 0,
    durationMsTotal: 0,
    findingsPosted: 0,
    findingsSummarized: 0,
    accepted: 0,
    rejected: 0,
    ...counts,
  }
}

/** The consecutive days from 2026-12-01, `count` of them. */
function series(count: number, counts: (index: number) => Partial<MetricsDay> = () => ({})) {
  return Array.from({ length: count }, (_, index) =>
    day(`2026-12-${String(index + 1).padStart(2, '0')}`, counts(index)),
  )
}

describe('weeksOf', () => {
  it('adds up seven days in a row, so the last week ends on the last day', () => {
    const days = series(14, (index) => ({
      reviews: 1,
      durationMsTotal: 1000 * (index + 1),
      findingsPosted: 2,
      findingsSummarized: index < 7 ? 1 : 0,
      accepted: index === 13 ? 3 : 0,
      rejected: index === 0 ? 1 : 0,
    }))

    expect(weeksOf(days)).toEqual([
      {
        from: '2026-12-01',
        to: '2026-12-07',
        reviews: 7,
        durationMsTotal: 28_000,
        findingsPosted: 14,
        findingsSummarized: 7,
        accepted: 0,
        rejected: 1,
      },
      {
        from: '2026-12-08',
        to: '2026-12-14',
        reviews: 7,
        durationMsTotal: 77_000,
        findingsPosted: 14,
        findingsSummarized: 0,
        accepted: 3,
        rejected: 0,
      },
    ])
  })

  it('starts with a shorter week when the days do not make whole weeks', () => {
    const weeks = weeksOf(series(9, () => ({ reviews: 1 })))

    expect(weeks.map(({ from, to, reviews }) => ({ from, to, reviews }))).toEqual([
      { from: '2026-12-01', to: '2026-12-02', reviews: 2 },
      { from: '2026-12-03', to: '2026-12-09', reviews: 7 },
    ])
  })

  it('has no week without days', () => {
    expect(weeksOf([])).toEqual([])
  })
})

describe('averageMs', () => {
  it('divides the total time by the reviews, and has no average without reviews', () => {
    expect(averageMs(90_000, 3)).toBe(30_000)
    expect(averageMs(0, 0)).toBeNull()
  })
})

describe('acceptanceRate', () => {
  it('counts only the findings that someone accepted or rejected', () => {
    expect(acceptanceRate(3, 1)).toBe(0.75)
    expect(acceptanceRate(0, 2)).toBe(0)
    expect(acceptanceRate(0, 0)).toBeNull()
  })
})

describe('largestFirst', () => {
  it('sorts by count, keeping the given order between equal counts', () => {
    const counts = [
      { name: 'a', count: 1 },
      { name: 'b', count: 3 },
      { name: 'c', count: 1 },
      { name: 'd', count: 0 },
    ]

    expect(largestFirst(counts).map((each) => each.name)).toEqual(['b', 'a', 'c', 'd'])
    expect(counts.map((each) => each.name)).toEqual(['a', 'b', 'c', 'd'])
  })
})
