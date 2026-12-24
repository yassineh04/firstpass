/**
 * Dates and numbers in the reader's language and, for dates, time zone. The API sends
 * every date in ISO 8601 UTC. `timeZone` is only given by tests; the browser's own is used otherwise.
 */

export function formatDateTime(iso: string, locale: string, timeZone?: string): string {
  return new Intl.DateTimeFormat(locale, {
    dateStyle: 'medium',
    timeStyle: 'short',
    timeZone,
  }).format(new Date(iso))
}

export function formatDate(iso: string, locale: string, timeZone?: string): string {
  return new Intl.DateTimeFormat(locale, { dateStyle: 'medium', timeZone }).format(new Date(iso))
}

export function formatNumber(value: number, locale: string): string {
  return new Intl.NumberFormat(locale).format(value)
}

/**
 * A span of UTC days, as the API sends them (`2026-12-17`), written short: "Dec 17 – 23". The
 * year shows only when the span crosses one.
 */
export function formatDayRange(from: string, to: string, locale: string): string {
  return new Intl.DateTimeFormat(locale, {
    month: 'short',
    day: 'numeric',
    timeZone: 'UTC',
  }).formatRange(new Date(from), new Date(to))
}

/** A share between 0 and 1 as a whole percentage. */
export function formatPercent(share: number, locale: string): string {
  return new Intl.NumberFormat(locale, { style: 'percent', maximumFractionDigits: 0 }).format(share)
}

/** A duration in milliseconds as seconds with at most one decimal, without the unit. */
export function formatSeconds(durationMs: number, locale: string): string {
  return new Intl.NumberFormat(locale, { maximumFractionDigits: 1 }).format(durationMs / 1000)
}
