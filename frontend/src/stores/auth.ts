import { defineStore } from 'pinia'
import { computed, shallowRef } from 'vue'

import { createApiClient } from '@/api/client'
import type { Profile } from '@/api/types'
import { leaveTo } from '@/browser'
import { config } from '@/config'

interface Session {
  token: string
  /** End of the session, in milliseconds since 1970. */
  expiresAt: number
  user: Profile
}

/**
 * The signed-in user (ADR 0006). The session token stays in memory, never in localStorage: a reload
 * signs in again through GitHub, which comes straight back while the app stays authorized.
 */
export const useAuthStore = defineStore('auth', () => {
  const session = shallowRef<Session | null>(null)
  const user = computed(() => session.value?.user ?? null)

  function token(): string | null {
    const current = session.value
    if (current && current.expiresAt > Date.now()) {
      return current.token
    }
    expire()
    return null
  }

  function isSignedIn(): boolean {
    return token() !== null
  }

  /** Forgets the session, for instance when the API no longer accepts its token. */
  function expire() {
    session.value = null
  }

  const api = createApiClient({ baseUrl: config.apiBaseUrl, token, onUnauthorized: expire })

  /** Sends the browser to GitHub through the API; it comes back to /auth, then to `returnTo`. */
  function startSignIn(returnTo = '/repos') {
    leaveTo(`${config.apiBaseUrl}/api/v1/auth/login?${new URLSearchParams({ returnTo })}`)
  }

  /** Trades the one-time code from the /auth address for the session token. */
  async function completeSignIn(code: string) {
    const signedIn = await api.call('post', '/api/v1/auth/exchange', { body: { code } })
    session.value = {
      token: signedIn.token,
      expiresAt: Date.parse(signedIn.expiresAt),
      user: signedIn.user,
    }
  }

  /** Ends the session at the API, then here, even when the API cannot be reached. */
  async function signOut() {
    if (token()) {
      await api.call('post', '/api/v1/auth/logout').catch(() => undefined)
    }
    expire()
  }

  return { user, token, isSignedIn, expire, startSignIn, completeSignIn, signOut }
})
