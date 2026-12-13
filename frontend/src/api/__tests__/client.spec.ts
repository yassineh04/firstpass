import { describe, expect, it, vi } from 'vitest'

import { createApiClient, type ApiClientOptions } from '@/api/client'
import { ApiError } from '@/api/problem'

function json(status: number, body: unknown, contentType = 'application/json') {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': contentType } })
}

function clientWith(
  answer: () => Response | Promise<Response>,
  overrides: Partial<ApiClientOptions> = {},
) {
  const fetch = vi.fn<typeof globalThis.fetch>(async () => answer())
  const onUnauthorized = vi.fn()
  const client = createApiClient({
    baseUrl: 'http://127.0.0.1:8081/',
    token: () => 'the-token',
    onUnauthorized,
    fetch,
    ...overrides,
  })
  const sent = () => {
    const [url, init] = fetch.mock.calls[0] ?? []
    return { url: String(url), init: init ?? {}, headers: new Headers(init?.headers) }
  }
  return { client, fetch, onUnauthorized, sent }
}

describe('createApiClient', () => {
  it('fills the path parameters, encodes them and adds the query', async () => {
    const { client, sent } = clientWith(() =>
      json(200, { repository: {}, reviews: [], next: null }),
    )

    await client.call('get', '/api/v1/repos/{repoId}/reviews', {
      path: { repoId: 42 },
      query: { cursor: 'a b/c' },
    })

    expect(sent().url).toBe('http://127.0.0.1:8081/api/v1/repos/42/reviews?cursor=a+b%2Fc')
    expect(sent().init.method).toBe('GET')
  })

  it('encodes a path parameter, so it cannot change the route', async () => {
    const { client, sent } = clientWith(() => json(200, {}))

    await client.call('get', '/api/v1/reviews/{runId}', { path: { runId: '../me x' } })

    expect(sent().url).toBe('http://127.0.0.1:8081/api/v1/reviews/..%2Fme%20x')
  })

  it('sends the session token and a JSON body, and returns the JSON answer', async () => {
    const signedIn = {
      token: 't',
      tokenType: 'Bearer',
      expiresAt: '2026-12-12T20:00:00Z',
      user: { id: 1, login: 'octocat', avatarUrl: null },
    }
    const { client, sent } = clientWith(() => json(200, signedIn))

    const answer = await client.call('post', '/api/v1/auth/exchange', { body: { code: 'abc' } })

    expect(answer).toEqual(signedIn)
    expect(sent().headers.get('Authorization')).toBe('Bearer the-token')
    expect(sent().headers.get('Content-Type')).toBe('application/json')
    expect(sent().init.body).toBe('{"code":"abc"}')
  })

  it('sends no Authorization header when signed out', async () => {
    const { client, sent } = clientWith(() => new Response(null, { status: 204 }), {
      token: () => null,
    })

    const answer = await client.call('post', '/api/v1/auth/logout')

    expect(answer).toBeUndefined()
    expect(sent().headers.has('Authorization')).toBe(false)
    expect(sent().headers.has('Content-Type')).toBe(false)
  })

  it('turns a Problem Details answer into an ApiError with its stable code', async () => {
    const problem = { status: 400, title: 'Bad Request', code: 'invalid_exchange_code' }
    const { client } = clientWith(() => json(400, problem, 'application/problem+json'))

    const failure = await client
      .call('post', '/api/v1/auth/exchange', { body: { code: 'used' } })
      .catch((error: unknown) => error)

    expect(failure).toBeInstanceOf(ApiError)
    expect(failure).toMatchObject({ status: 400, code: 'invalid_exchange_code', problem })
  })

  it('gives an unknown_error code to an answer that is not Problem Details', async () => {
    const { client } = clientWith(() => new Response('<html>Bad gateway</html>', { status: 502 }))

    const failure = await client.call('get', '/api/v1/me').catch((error: unknown) => error)

    expect(failure).toMatchObject({ status: 502, code: 'unknown_error', problem: null })
  })

  it('ends the session when the API refuses the token', async () => {
    const { client, onUnauthorized } = clientWith(() =>
      json(401, { status: 401, code: 'unauthenticated' }, 'application/problem+json'),
    )

    const failure = await client.call('get', '/api/v1/me').catch((error: unknown) => error)

    expect(failure).toMatchObject({ status: 401, code: 'unauthenticated' })
    expect(onUnauthorized).toHaveBeenCalledOnce()
  })

  it('does not end a session that was never there', async () => {
    const { client, onUnauthorized } = clientWith(
      () => json(401, { status: 401, code: 'unauthenticated' }, 'application/problem+json'),
      { token: () => null },
    )

    await client.call('get', '/api/v1/me').catch(() => undefined)

    expect(onUnauthorized).not.toHaveBeenCalled()
  })

  it('reports a network failure with the network_error code', async () => {
    const { client } = clientWith(() => {
      throw new TypeError('Failed to fetch')
    })

    const failure = await client.call('get', '/api/v1/me').catch((error: unknown) => error)

    expect(failure).toMatchObject({ status: 0, code: 'network_error' })
  })

  it('refuses to call a route with a missing path parameter', async () => {
    const { client, fetch } = clientWith(() => json(200, {}))

    await expect(client.call('get', '/api/v1/reviews/{runId}')).rejects.toThrow(
      'Missing path parameter runId',
    )
    expect(fetch).not.toHaveBeenCalled()
  })
})
