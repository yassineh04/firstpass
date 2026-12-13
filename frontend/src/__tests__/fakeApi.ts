import { vi } from 'vitest'

import type { Installation, Repository, Usage } from '@/api/types'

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
