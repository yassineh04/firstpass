import type { Page, Route } from '@playwright/test'

/** The API address that the dashboard is built with when VITE_API_BASE_URL is not set. */
const API = 'http://127.0.0.1:8081/api/v1'

/** The CORS headers the real API sends to the dashboard origin. */
function corsFor(dashboard: string) {
  return {
    'Access-Control-Allow-Origin': new URL(dashboard).origin,
    'Access-Control-Allow-Methods': 'GET, POST, PUT, PATCH',
    'Access-Control-Allow-Headers': 'Authorization, Content-Type',
  }
}

/** Answers the browser's CORS preflight, or the request itself with `answer`. */
function withPreflight(
  dashboard: string,
  answer: (route: Route) => { status: number; json?: unknown },
) {
  const cors = corsFor(dashboard)
  return (route: Route) => {
    if (route.request().method() === 'OPTIONS') {
      return route.fulfill({ status: 204, headers: cors })
    }
    const { status, json } = answer(route)
    return json === undefined
      ? route.fulfill({ status, headers: cors })
      : route.fulfill({
          status,
          headers: cors,
          contentType: status >= 400 ? 'application/problem+json' : 'application/json',
          body: JSON.stringify(json),
        })
  }
}

/**
 * Plays the API and GitHub during the sign-in: GitHub always agrees and the one-time code always
 * works.
 */
export async function fakeSignIn(page: Page, dashboard: string, login = 'octocat') {
  const origin = new URL(dashboard).origin

  // The browser leaves for the API, which would go to GitHub and come back with a code. WebKit
  // refuses a faked redirect status, so a page that replaces itself plays the redirects.
  await page.route(`${API}/auth/login**`, (route) => {
    const returnTo = new URL(route.request().url()).searchParams.get('returnTo') ?? '/repos'
    const back = `${origin}/#/auth?code=e2e-code&returnTo=${encodeURIComponent(returnTo)}`
    return route.fulfill({
      status: 200,
      contentType: 'text/html',
      body: `<!doctype html><script>location.replace(${JSON.stringify(back)})</script>`,
    })
  })

  await page.route(
    `${API}/auth/exchange`,
    withPreflight(dashboard, () => ({
      status: 200,
      json: {
        token: 'e2e-session-token',
        tokenType: 'Bearer',
        expiresAt: new Date(Date.now() + 3_600_000).toISOString(),
        user: { id: 583231, login, avatarUrl: null },
      },
    })),
  )

  await page.route(
    `${API}/auth/logout`,
    withPreflight(dashboard, () => ({ status: 204 })),
  )
}

export const repositories = {
  api: {
    id: 201,
    installationId: 101,
    fullName: 'octo-org/api',
    private: false,
    enabled: true,
    permission: 'ADMIN',
    consent: null,
  },
  secret: {
    id: 202,
    installationId: 101,
    fullName: 'octo-org/secret-sauce',
    private: true,
    enabled: false,
    permission: 'ADMIN',
    consent: null,
  },
  docs: {
    id: 203,
    installationId: 101,
    fullName: 'octo-org/docs',
    private: false,
    enabled: false,
    permission: 'READ',
    consent: null,
  },
}

/**
 * The metrics of the last `days` UTC days, ending today: two reviews every fifth day, each with
 * four findings, one of them accepted.
 */
function metricsOf(days: number) {
  const today = Date.parse(new Date().toISOString().slice(0, 10))
  const series = Array.from({ length: days }, (_, index) => {
    const active = index % 5 === 2
    return {
      day: new Date(today - (days - 1 - index) * 86_400_000).toISOString().slice(0, 10),
      reviews: active ? 2 : 0,
      durationMsTotal: active ? 76_000 : 0,
      findingsPosted: active ? 3 : 0,
      findingsSummarized: active ? 1 : 0,
      accepted: active ? 1 : 0,
      rejected: 0,
    }
  })
  const sum = (key: Exclude<keyof (typeof series)[number], 'day'>) =>
    series.reduce((total, day) => total + day[key], 0)
  const findings = sum('findingsPosted') + sum('findingsSummarized')
  const critical = Math.min(1, findings)
  const nit = Math.min(2, findings - critical)
  const major = Math.floor((findings - critical - nit) / 2)
  const minor = findings - critical - nit - major
  return {
    from: series[0]?.day,
    to: series[series.length - 1]?.day,
    days: series,
    totals: {
      reviews: sum('reviews'),
      durationMsTotal: sum('durationMsTotal'),
      findingsPosted: sum('findingsPosted'),
      findingsSummarized: sum('findingsSummarized'),
      accepted: sum('accepted'),
      rejected: sum('rejected'),
      bySeverity: [
        { severity: 'CRITICAL', count: critical },
        { severity: 'MAJOR', count: major },
        { severity: 'MINOR', count: minor },
        { severity: 'NIT', count: nit },
      ],
      byCategory: [
        { category: 'BUG', count: critical + major },
        { category: 'SECURITY', count: 0 },
        { category: 'PERFORMANCE', count: 0 },
        { category: 'RELIABILITY', count: 0 },
        { category: 'TESTS', count: nit },
        { category: 'READABILITY', count: minor },
        { category: 'MAINTAINABILITY', count: 0 },
      ],
    },
  }
}

/** What the dashboard sent to change a repository: its id and the JSON body. */
export interface RepositoryChange {
  repoId: number
  body: { enabled: boolean; consent: boolean }
}

/**
 * Plays the API of a signed-in user with one installation and three repositories. A change is
 * accepted unless `refuseChange` gives the status and code to answer; `changes` lists what was sent.
 */
export async function fakeDashboard(
  page: Page,
  dashboard: string,
  options: { refuseChange?: { status: number; code: string } } = {},
) {
  const changes: RepositoryChange[] = []

  await page.route(
    `${API}/installations`,
    withPreflight(dashboard, () => ({
      status: 200,
      json: [{ id: 101, account: 'octo-org', accountType: 'Organization', suspended: false }],
    })),
  )
  await page.route(
    `${API}/usage`,
    withPreflight(dashboard, () => ({
      status: 200,
      json: [
        {
          installationId: 101,
          account: 'octo-org',
          reviews: 3,
          limit: 20,
          resetsAt: new Date(Date.now() + 3_600_000).toISOString(),
        },
      ],
    })),
  )
  await page.route(
    `${API}/installations/101/repos`,
    withPreflight(dashboard, () => ({ status: 200, json: Object.values(repositories) })),
  )
  await page.route(
    `${API}/repos/*`,
    withPreflight(dashboard, (route) => {
      const repoId = Number(new URL(route.request().url()).pathname.split('/').pop())
      const body = route.request().postDataJSON() as RepositoryChange['body']
      changes.push({ repoId, body })
      const refusal = options.refuseChange
      if (refusal) {
        return { status: refusal.status, json: { status: refusal.status, code: refusal.code } }
      }
      const repository = Object.values(repositories).find((each) => each.id === repoId)
      const consent =
        repository?.private && body.enabled
          ? { by: 'octocat', at: new Date().toISOString() }
          : (repository?.consent ?? null)
      return { status: 200, json: { ...repository, enabled: body.enabled, consent } }
    }),
  )

  const reviewOf = (runId: string, pullRequest: number, minutesAgo: number) => ({
    runId,
    pullRequest,
    pullRequestUrl: `https://github.com/octo-org/api/pull/${pullRequest}`,
    headSha: '0123456789abcdef0123456789abcdef01234567',
    trigger: 'SYNCHRONIZE',
    status: 'PUBLISHED',
    receivedAt: new Date(Date.now() - minutesAgo * 60_000).toISOString(),
    startedAt: new Date(Date.now() - minutesAgo * 60_000).toISOString(),
    durationMs: 38_000,
    providers: [
      { provider: 'gemini', model: 'gemini-2.5-flash', calls: 1, tokensIn: 5000, tokensOut: 800 },
    ],
    filesReviewed: 3,
    filesSkipped: 0,
    findingsPosted: 2,
    findingsSummarized: 1,
  })
  const api = repositories.api
  await page.route(
    `${API}/repos/201/reviews**`,
    withPreflight(dashboard, (route) => {
      const cursor = new URL(route.request().url()).searchParams.get('cursor')
      return cursor === 'page-2'
        ? {
            status: 200,
            json: { repository: api, reviews: [reviewOf('run-2', 11, 90)], next: null },
          }
        : {
            status: 200,
            json: { repository: api, reviews: [reviewOf('run-1', 12, 5)], next: 'page-2' },
          }
    }),
  )
  await page.route(
    `${API}/reviews/*`,
    withPreflight(dashboard, () => ({
      status: 200,
      json: {
        repository: api,
        review: reviewOf('run-1', 12, 5),
        findings: [
          {
            index: 0,
            path: 'src/orders.ts',
            line: 42,
            startLine: 40,
            severity: 'CRITICAL',
            category: 'SECURITY',
            title: 'The query is built from user input',
            body: 'The order id goes straight into the SQL text.\nUse a bound parameter.',
            suggestion: 'db.query("SELECT * FROM orders WHERE id = ?", [orderId])',
            confidence: 0.92,
            inline: true,
            url: 'https://github.com/octo-org/api/blob/0123456/src/orders.ts#L40-L42',
            commentUrl: 'https://github.com/octo-org/api/pull/12#discussion_r900',
            feedback: 'ACCEPTED',
          },
          {
            index: 1,
            path: 'src/total.ts',
            line: 7,
            startLine: null,
            severity: 'MINOR',
            category: 'READABILITY',
            title: 'The name hides what the value holds',
            body: 'A name such as totalInCents says the unit.',
            suggestion: null,
            confidence: 0.7,
            inline: false,
            url: 'https://github.com/octo-org/api/blob/0123456/src/total.ts#L7',
            commentUrl: null,
            feedback: 'NONE',
          },
        ],
      },
    })),
  )

  await page.route(
    `${API}/repos/201/metrics**`,
    withPreflight(dashboard, (route) => {
      const days = Number(new URL(route.request().url()).searchParams.get('days') ?? 30)
      return { status: 200, json: { repository: api, ...metricsOf(days) } }
    }),
  )

  const saves: unknown[] = []
  let dashboardSettings: Record<string, unknown> = {}
  const settingsView = () => ({
    repository: api,
    settings: [
      { key: 'enabled', value: true, source: 'DEFAULT', expected: null },
      {
        key: 'language',
        value: dashboardSettings.language ?? 'en',
        source: dashboardSettings.language ? 'DASHBOARD' : 'DEFAULT',
        expected: { kind: 'one_of', values: ['en', 'fr'] },
      },
      {
        key: 'max_comments',
        value: dashboardSettings.max_comments ?? 10,
        source: dashboardSettings.max_comments ? 'DASHBOARD' : 'DEFAULT',
        expected: { kind: 'whole_number', min: 0, max: 50 },
      },
      {
        key: 'focus',
        value: ['bug', 'security'],
        source: 'FILE',
        expected: { kind: 'list_of', values: ['bug', 'security', 'tests'] },
      },
      {
        key: 'instructions',
        value: '',
        source: 'DEFAULT',
        expected: { kind: 'text', maxLength: 1000 },
      },
    ],
    dashboard: dashboardSettings,
    updatedBy: Object.keys(dashboardSettings).length > 0 ? 'octocat' : null,
    updatedAt: Object.keys(dashboardSettings).length > 0 ? new Date().toISOString() : null,
    file: {
      ref: 'main',
      readAt: new Date(Date.now() - 5 * 60_000).toISOString(),
      found: true,
      settings: { focus: ['bug', 'security'] },
      issues: [],
    },
  })
  await page.route(
    `${API}/repos/201/settings`,
    withPreflight(dashboard, (route) => {
      if (route.request().method() !== 'PUT') {
        return { status: 200, json: settingsView() }
      }
      const body = route.request().postDataJSON() as Record<string, unknown>
      saves.push(body)
      const maxComments = body.max_comments
      if (typeof maxComments === 'number' && maxComments > 50) {
        return {
          status: 400,
          json: {
            status: 400,
            code: 'invalid_settings',
            errors: [
              {
                setting: 'max_comments',
                problem: 'INVALID_VALUE',
                expected: { kind: 'whole_number', min: 0, max: 50 },
              },
            ],
          },
        }
      }
      dashboardSettings = body
      return { status: 200, json: settingsView() }
    }),
  )

  return { changes, saves }
}
