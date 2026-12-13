import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { defineComponent } from 'vue'
import { createMemoryHistory } from 'vue-router'

import type { ApiClient } from '@/api/client'
import { jsonAnswer, signIn } from '@/__tests__/signIn'
import { leaveTo } from '@/browser'
import { useApi } from '@/composables/useApi'
import { createAppI18n } from '@/i18n'
import { createAppRouter } from '@/router'
import { useAuthStore } from '@/stores/auth'

vi.mock('@/browser', () => ({ leaveTo: vi.fn() }))

async function apiOnPage(path: string): Promise<ApiClient> {
  setActivePinia(createPinia())
  await signIn()
  const router = createAppRouter(createMemoryHistory())
  await router.push(path)
  let api: ApiClient | undefined
  const Probe = defineComponent({
    setup() {
      api = useApi()
      return () => null
    },
  })
  mount(Probe, { global: { plugins: [createAppI18n('en'), router] } })
  return api as ApiClient
}

describe('useApi', () => {
  afterEach(() => {
    vi.mocked(leaveTo).mockReset()
    vi.unstubAllGlobals()
  })

  it('sends the session token', async () => {
    const api = await apiOnPage('/repos')
    const fetch = vi.fn(async () => jsonAnswer(200, { id: 1, login: 'octocat', avatarUrl: null }))
    vi.stubGlobal('fetch', fetch)

    await api.call('get', '/api/v1/me')

    const [, init] = fetch.mock.calls[0] as unknown as [string, RequestInit]
    expect(new Headers(init.headers).get('Authorization')).toBe('Bearer test-session-token')
  })

  it('signs in again, back to the current page, when the API refuses the token', async () => {
    const api = await apiOnPage('/how-it-works')
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => jsonAnswer(401, { status: 401, code: 'unauthenticated' })),
    )

    await api.call('get', '/api/v1/me').catch(() => undefined)
    await flushPromises()

    expect(useAuthStore().isSignedIn()).toBe(false)
    expect(leaveTo).toHaveBeenCalledWith(
      'http://127.0.0.1:8081/api/v1/auth/login?returnTo=%2Fhow-it-works',
    )
  })
})
