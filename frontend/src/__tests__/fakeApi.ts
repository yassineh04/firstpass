import { vi } from 'vitest'

import type {
  Finding,
  Installation,
  MetricsDay,
  Repository,
  RepositoryMetrics,
  RepositorySettings,
  Review,
  Usage,
} from '@/api/types'

import { jsonAnswer } from './signIn'

/** One request that reached the fake API. */
export interface SeenRequest {
  method: string
  path: string
  body: unknown
}

/** Answers one request; it gets the JSON body that was sent, if any. */
export type FakeRoute = (body: unknown) => Response | Promise<Response>

/**
 * A fetch that plays the dashboard API: routes are keyed by method and path, such as
 * `GET /api/v1/installations`, with or without the query string. Any other route gets a 404.
 */
export function fakeFetch(routes: Record<string, FakeRoute>) {
  const requests: SeenRequest[] = []
  const fetch = vi.fn<typeof globalThis.fetch>(async (input, init) => {
    const url = new URL(input instanceof Request ? input.url : String(input))
    const method = init?.method ?? 'GET'
    const body: unknown = typeof init?.body === 'string' ? JSON.parse(init.body) : undefined
    const path = `${url.pathname}${url.search}`
    requests.push({ method, path, body })
    const route = routes[`${method} ${path}`] ?? routes[`${method} ${url.pathname}`]
    return route ? route(body) : jsonAnswer(404, { status: 404, code: 'not_found' })
  })
  return { fetch, requests }
}

export function installation(overrides: Partial<Installation> = {}): Installation {
  return {
    id: 101,
    account: 'octo-org',
    accountType: 'Organization',
    suspended: false,
    ...overrides,
  }
}

export function repository(overrides: Partial<Repository> = {}): Repository {
  return {
    id: 201,
    installationId: 101,
    fullName: 'octo-org/api',
    private: false,
    enabled: false,
    permission: 'ADMIN',
    consent: null,
    ...overrides,
  }
}

export function usage(overrides: Partial<Usage> = {}): Usage {
  return {
    installationId: 101,
    account: 'octo-org',
    reviews: 3,
    limit: 20,
    resetsAt: '2026-12-13T00:00:00Z',
    ...overrides,
  }
}

export function review(overrides: Partial<Review> = {}): Review {
  return {
    runId: 'run-1',
    pullRequest: 12,
    pullRequestUrl: 'https://github.com/octo-org/api/pull/12',
    headSha: '0123456789abcdef0123456789abcdef01234567',
    trigger: 'OPENED',
    status: 'PUBLISHED',
    receivedAt: '2026-12-12T09:59:58Z',
    startedAt: '2026-12-12T10:00:00Z',
    durationMs: 41_300,
    providers: [
      { provider: 'gemini', model: 'gemini-2.5-flash', calls: 2, tokensIn: 9000, tokensOut: 1200 },
    ],
    filesReviewed: 4,
    filesSkipped: 1,
    findingsPosted: 3,
    findingsSummarized: 1,
    ...overrides,
  }
}

export function finding(overrides: Partial<Finding> = {}): Finding {
  return {
    index: 0,
    path: 'src/app.ts',
    line: 14,
    startLine: null,
    severity: 'MAJOR',
    category: 'BUG',
    title: 'The total ignores refunds',
    body: 'Refunds are negative, so the sum is too high.',
    suggestion: null,
    confidence: 0.9,
    inline: true,
    url: 'https://github.com/octo-org/api/blob/0123456/src/app.ts#L14',
    commentUrl: null,
    feedback: 'NONE',
    ...overrides,
  }
}

/** What GET /repos/{id}/settings answers before any save, with some settings of each kind. */
export function settingsView(overrides: Partial<RepositorySettings> = {}): RepositorySettings {
  return {
    repository: repository(),
    settings: [
      { key: 'enabled', value: true, source: 'DEFAULT', expected: null },
      {
        key: 'language',
        value: 'en',
        source: 'DEFAULT',
        expected: { kind: 'one_of', values: ['en', 'fr'] },
      },
      {
        key: 'max_comments',
        value: 10,
        source: 'DEFAULT',
        expected: { kind: 'whole_number', min: 0, max: 50 },
      },
      {
        key: 'focus',
        value: ['bug', 'security'],
        source: 'DEFAULT',
        expected: { kind: 'list_of', values: ['bug', 'security', 'tests'] },
      },
      {
        key: 'exclude',
        value: [],
        source: 'DEFAULT',
        expected: { kind: 'patterns', maxLength: 200, maxItems: 50 },
      },
      {
        key: 'suggestions',
        value: true,
        source: 'DEFAULT',
        expected: { kind: 'true_or_false' },
      },
      {
        key: 'instructions',
        value: '',
        source: 'DEFAULT',
        expected: { kind: 'text', maxLength: 1000 },
      },
    ],
    dashboard: {},
    updatedBy: null,
    updatedAt: null,
    file: null,
    ...overrides,
  }
}

/** `count` UTC days in a row from `from`, idle except for the counts given by day. */
export function metricsDays(
  from: string,
  count: number,
  activity: Record<string, Partial<Omit<MetricsDay, 'day'>>> = {},
): MetricsDay[] {
  return Array.from({ length: count }, (_, index) => {
    const day = new Date(Date.parse(from) + index * 86_400_000).toISOString().slice(0, 10)
    return {
      day,
      reviews: 0,
      durationMsTotal: 0,
      findingsPosted: 0,
      findingsSummarized: 0,
      accepted: 0,
      rejected: 0,
      ...activity[day],
    }
  })
}

/**
 * What GET /repos/201/metrics?days=28 answers on 2026-12-23: six reviews over four weeks, the
 * second week idle, with nine findings.
 */
export function metricsView(overrides: Partial<RepositoryMetrics> = {}): RepositoryMetrics {
  return {
    repository: repository(),
    from: '2026-11-26',
    to: '2026-12-23',
    days: metricsDays('2026-11-26', 28, {
      '2026-11-29': { reviews: 1, durationMsTotal: 30_000, findingsPosted: 2 },
      '2026-12-10': {
        reviews: 3,
        durationMsTotal: 120_000,
        findingsPosted: 4,
        findingsSummarized: 1,
        accepted: 2,
        rejected: 1,
      },
      '2026-12-20': {
        reviews: 2,
        durationMsTotal: 80_000,
        findingsPosted: 1,
        findingsSummarized: 1,
        accepted: 1,
      },
    }),
    totals: {
      reviews: 6,
      durationMsTotal: 230_000,
      findingsPosted: 7,
      findingsSummarized: 2,
      accepted: 3,
      rejected: 1,
      bySeverity: [
        { severity: 'CRITICAL', count: 1 },
        { severity: 'MAJOR', count: 3 },
        { severity: 'MINOR', count: 4 },
        { severity: 'NIT', count: 1 },
      ],
      byCategory: [
        { category: 'BUG', count: 3 },
        { category: 'SECURITY', count: 1 },
        { category: 'PERFORMANCE', count: 0 },
        { category: 'RELIABILITY', count: 0 },
        { category: 'TESTS', count: 2 },
        { category: 'READABILITY', count: 3 },
        { category: 'MAINTAINABILITY', count: 0 },
      ],
    },
    ...overrides,
  }
}
