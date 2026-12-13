import { vi } from 'vitest'

import { useAuthStore } from '@/stores/auth'

/** A JSON answer, as the API would send it. */
export function jsonAnswer(status: number, body?: unknown) {
  return new Response(body === undefined ? null : JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  })
}

/** What POST /api/v1/auth/exchange answers, for a session of one hour. */
export function signedInAnswer(login = 'octocat') {
  return jsonAnswer(200, {
    token: 'test-session-token',
    tokenType: 'Bearer',
    expiresAt: new Date(Date.now() + 3_600_000).toISOString(),
    user: { id: 583231, login, avatarUrl: null },
  })
}

/** Signs in through the store, with the API answer faked; needs an active Pinia. */
export async function signIn(login = 'octocat') {
  vi.stubGlobal(
    'fetch',
    vi.fn(async () => signedInAnswer(login)),
  )
  try {
    await useAuthStore().completeSignIn('test-code')
  } finally {
    vi.unstubAllGlobals()
  }
}
