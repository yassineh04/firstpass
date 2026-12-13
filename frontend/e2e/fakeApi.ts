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

  // The browser leaves for the API, which would go to GitHub and come back with a code.
  await page.route(`${API}/auth/login**`, (route) => {
    const returnTo = new URL(route.request().url()).searchParams.get('returnTo') ?? '/repos'
    const back = `${origin}/#/auth?code=e2e-code&returnTo=${encodeURIComponent(returnTo)}`
    return route.fulfill({ status: 302, headers: { Location: back } })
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
    fullName: 'octo-org/api',
    private: false,
    enabled: true,
    permission: 'ADMIN',
    consent: null,
  },
  secret: {
    id: 202,
    fullName: 'octo-org/secret-sauce',
    private: true,
    enabled: false,
    permission: 'ADMIN',
    consent: null,
  },
  docs: {
    id: 203,
    fullName: 'octo-org/docs',
    private: false,
    enabled: false,
    permission: 'READ',
    consent: null,
  },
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

  return { changes }
}
