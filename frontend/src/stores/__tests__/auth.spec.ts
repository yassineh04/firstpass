import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

import { leaveTo } from '@/browser'
import { useAuthStore } from '@/stores/auth'

vi.mock('@/browser', () => ({ leaveTo: vi.fn() }))

const NOW = Date.parse('2026-12-12T18:00:00Z')

function signedIn(expiresAt = '2026-12-12T19:00:00Z') {
  return {
    token: 'session-token',
    tokenType: 'Bearer',
    expiresAt,
    user: { id: 583231, login: 'octocat', avatarUrl: null },
  }
}

function answer(status: number, body?: unknown) {
  return new Response(body === undefined ? null : JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  })
}

describe('useAuthStore', () => {
  const fetch = vi.fn<typeof globalThis.fetch>()

  beforeEach(() => {
    setActivePinia(createPinia())
    vi.useFakeTimers({ toFake: ['Date'] })
    vi.setSystemTime(NOW)
    vi.stubGlobal('fetch', fetch)
  })

  afterEach(() => {
    vi.useRealTimers()
    vi.unstubAllGlobals()
    fetch.mockReset()
    vi.mocked(leaveTo).mockReset()
  })

  it('starts signed out', () => {
    const auth = useAuthStore()

    expect(auth.isSignedIn()).toBe(false)
    expect(auth.user).toBeNull()
  })

  it('sends the browser to the API sign-in with the page to come back to', () => {
    useAuthStore().startSignIn('/reviews/abc-123')

    expect(leaveTo).toHaveBeenCalledWith(
      'http://127.0.0.1:8081/api/v1/auth/login?returnTo=%2Freviews%2Fabc-123',
    )
  })

  it('comes back to the repositories by default', () => {
    useAuthStore().startSignIn()

    expect(leaveTo).toHaveBeenCalledWith(
      'http://127.0.0.1:8081/api/v1/auth/login?returnTo=%2Frepos',
    )
  })

  it('trades the one-time code for a session kept in memory only', async () => {
    fetch.mockResolvedValueOnce(answer(200, signedIn()))
    const auth = useAuthStore()

    await auth.completeSignIn('one-time-code')

    const [url, init] = fetch.mock.calls[0] ?? []
    expect(String(url)).toBe('http://127.0.0.1:8081/api/v1/auth/exchange')
    expect(init?.body).toBe('{"code":"one-time-code"}')
    expect(auth.isSignedIn()).toBe(true)
    expect(auth.token()).toBe('session-token')
    expect(auth.user?.login).toBe('octocat')
    expect(JSON.stringify(window.localStorage)).not.toContain('session-token')
    expect(JSON.stringify(window.sessionStorage)).not.toContain('session-token')
  })

  it('forgets the session once it has expired', async () => {
    fetch.mockResolvedValueOnce(answer(200, signedIn()))
    const auth = useAuthStore()
    await auth.completeSignIn('one-time-code')

    vi.setSystemTime(Date.parse('2026-12-12T19:00:00Z'))

    expect(auth.isSignedIn()).toBe(false)
    expect(auth.token()).toBeNull()
    expect(auth.user).toBeNull()
  })

  it('stays signed out when the code is refused', async () => {
    fetch.mockResolvedValueOnce(answer(400, { status: 400, code: 'invalid_exchange_code' }))
    const auth = useAuthStore()

    await expect(auth.completeSignIn('used-code')).rejects.toMatchObject({
      code: 'invalid_exchange_code',
    })
    expect(auth.isSignedIn()).toBe(false)
  })

  it('ends the session at the API with its token, then forgets it', async () => {
    fetch.mockResolvedValueOnce(answer(200, signedIn())).mockResolvedValueOnce(answer(204))
    const auth = useAuthStore()
    await auth.completeSignIn('one-time-code')

    await auth.signOut()

    const [url, init] = fetch.mock.calls[1] ?? []
    expect(String(url)).toBe('http://127.0.0.1:8081/api/v1/auth/logout')
    expect(init?.method).toBe('POST')
    expect(new Headers(init?.headers).get('Authorization')).toBe('Bearer session-token')
    expect(auth.isSignedIn()).toBe(false)
  })

  it('forgets the session even when the API cannot be reached', async () => {
    fetch
      .mockResolvedValueOnce(answer(200, signedIn()))
      .mockRejectedValueOnce(new TypeError('Failed to fetch'))
    const auth = useAuthStore()
    await auth.completeSignIn('one-time-code')

    await auth.signOut()

    expect(auth.isSignedIn()).toBe(false)
  })

  it('does not call the API to sign out when there is no session', async () => {
    await useAuthStore().signOut()

    expect(fetch).not.toHaveBeenCalled()
  })
})
