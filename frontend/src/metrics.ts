import type { MetricsDay } from '@/api/types'

/** The counters of the days from `from` to `to`, both included (UTC days, as `2026-12-17`). */
export interface WeekMetrics {
  from: string
  to: string
  reviews: number
  durationMsTotal: number
  findingsPosted: number
  findingsSummarized: number
  accepted: number
  rejected: number
}

const DAYS_A_WEEK = 7

const COUNTERS = [
  'reviews',
  'durationMsTotal',
  'findingsPosted',
  'findingsSummarized',
  'accepted',
  'rejected',
] as const

/**
 * Groups the days the API sends, oldest first and one per day, into weeks of seven days that end
 * on the last day. Each week is then whole and ends on a known day, whatever day a week starts on
 * in the reader's country. Days that do not make a whole week form a shorter first week.
 */
export function weeksOf(days: readonly MetricsDay[]): WeekMetrics[] {
  const shift = (DAYS_A_WEEK - (days.length % DAYS_A_WEEK)) % DAYS_A_WEEK
  const weeks: WeekMetrics[] = []
  days.forEach((day, index) => {
    const current = weeks.at(-1)
    if (current && (index + shift) % DAYS_A_WEEK !== 0) {
      current.to = day.day
      for (const counter of COUNTERS) {
        current[counter] += day[counter]
      }
    } else {
      const { day: date, ...counts } = day
      weeks.push({ from: date, to: date, ...counts })
    }
  })
  return weeks
}

/** The average duration of a review, or null when there was none. */
export function averageMs(durationMsTotal: number, reviews: number): number | null {
  return reviews > 0 ? durationMsTotal / reviews : null
}

/**
 * The share of accepted findings among those someone accepted or rejected, or null while nobody
 * did. Findings without feedback do not count either way.
 */
export function acceptanceRate(accepted: number, rejected: number): number | null {
  const judged = accepted + rejected
  return judged > 0 ? accepted / judged : null
}

/** A sorted copy, largest count first; equal counts keep their order. */
export function largestFirst<T extends { count: number }>(counts: readonly T[]): T[] {
  return [...counts].sort((a, b) => b.count - a.count)
}
