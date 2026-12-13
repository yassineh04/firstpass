import type { Page } from '@playwright/test'

/** The API address that the dashboard is built with when VITE_API_BASE_URL is not set. */
const API = 'http://127.0.0.1:8081/api/v1'

/**
 * Plays the API and GitHub during the sign-in: GitHub always agrees and the one-time code always
 * works. The answers carry the CORS headers the real API sends to the dashboard origin.
 */
export async function fakeSignIn(page: Page, dashboard: string, login = 'octocat') {
  const origin = new URL(dashboard).origin
  const cors = {
    'Access-Control-Allow-Origin': origin,
    'Access-Control-Allow-Methods': 'GET, POST, PUT, PATCH',
    'Access-Control-Allow-Headers': 'Authorization, Content-Type',
  }

  // The browser leaves for the API, which would go to GitHub and come back with a code.
  await page.route(`${API}/auth/login**`, (route) => {
    const returnTo = new URL(route.request().url()).searchParams.get('returnTo') ?? '/repos'
    const back = `${origin}/#/auth?code=e2e-code&returnTo=${encodeURIComponent(returnTo)}`
    return route.fulfill({ status: 302, headers: { Location: back } })
  })

  await page.route(`${API}/auth/exchange`, (route) =>
    route.request().method() === 'OPTIONS'
      ? route.fulfill({ status: 204, headers: cors })
      : route.fulfill({
          status: 200,
          headers: cors,
          json: {
            token: 'e2e-session-token',
            tokenType: 'Bearer',
            expiresAt: new Date(Date.now() + 3_600_000).toISOString(),
            user: { id: 583231, login, avatarUrl: null },
          },
        }),
  )

  await page.route(`${API}/auth/logout`, (route) => route.fulfill({ status: 204, headers: cors }))
}
