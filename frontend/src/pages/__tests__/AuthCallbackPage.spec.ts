import { flushPromises, type VueWrapper } from '@vue/test-utils'
import { afterEach, describe, expect, it, vi } from 'vitest'

import { mountApp } from '@/__tests__/mountApp'
import { jsonAnswer, signedInAnswer } from '@/__tests__/signIn'
import { leaveTo } from '@/browser'
import { useAuthStore } from '@/stores/auth'

vi.mock('@/browser', () => ({ leaveTo: vi.fn() }))

describe('AuthCallbackPage', () => {
  let wrapper: VueWrapper | undefined

  afterEach(() => {
    wrapper?.unmount()
    wrapper = undefined
    vi.mocked(leaveTo).mockReset()
    vi.unstubAllGlobals()
  })

  async function open(path: string, answer: () => Response | Promise<Response>) {
    const fetch = vi.fn<typeof globalThis.fetch>(async () => answer())
    vi.stubGlobal('fetch', fetch)
    const mounted = await mountApp(path)
    wrapper = mounted.wrapper
    await flushPromises()
    return { ...mounted, fetch }
  }

  it('trades the code for a session, then opens the page to come back to', async () => {
    const { router, fetch } = await open('/auth?code=one-time&returnTo=/repos', signedInAnswer)

    // The repositories page is loaded on demand: wait for the navigation to end.
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/repos'))
    // The code is traded once; the repositories page then loads its own data.
    const exchanges = fetch.mock.calls.filter(([url]) => String(url).endsWith('/auth/exchange'))
    expect(exchanges).toHaveLength(1)
    expect(useAuthStore().user?.login).toBe('octocat')
    await vi.waitFor(() => expect(wrapper?.find('h1').text()).toBe('My repositories'))
  })

  it('opens the repositories when the page to come back to is not a dashboard route', async () => {
    const { router } = await open('/auth?code=one-time&returnTo=//evil.example', signedInAnswer)

    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/repos'))
  })

  it('explains a refused sign-in and offers to sign in again', async () => {
    const { router, fetch } = await open(
      '/auth?error=denied&returnTo=/how-it-works',
      signedInAnswer,
    )

    expect(fetch).not.toHaveBeenCalled()
    expect(wrapper?.find('[role="alert"]').text()).toContain(
      'FirstPass was not authorized on GitHub, so you are not signed in.',
    )
    expect(router.currentRoute.value.fullPath).toBe('/auth')

    await wrapper?.find('[role="alert"] button').trigger('click')
    expect(leaveTo).toHaveBeenCalledWith(
      'http://127.0.0.1:8081/api/v1/auth/login?returnTo=%2Fhow-it-works',
    )
  })

  it('removes a used code from the address and explains it', async () => {
    const { router } = await open('/auth?code=used&returnTo=/repos', () =>
      jsonAnswer(400, { status: 400, code: 'invalid_exchange_code' }),
    )

    expect(router.currentRoute.value.fullPath).toBe('/auth')
    expect(wrapper?.find('[role="alert"]').text()).toContain(
      'This sign-in link has expired or was already used.',
    )
    expect(useAuthStore().isSignedIn()).toBe(false)
  })

  it('explains that the API could not be reached', async () => {
    await open('/auth?code=one-time', () => {
      throw new TypeError('Failed to fetch')
    })

    expect(wrapper?.find('[role="alert"]').text()).toContain('FirstPass could not be reached.')
  })

  it('explains a visit without a code', async () => {
    await open('/auth', signedInAnswer)

    expect(wrapper?.find('[role="alert"]').text()).toContain(
      'This page did not receive a sign-in code.',
    )
  })

  it('gives the generic message for an error code it does not know', async () => {
    await open('/auth?error=something_new', signedInAnswer)

    expect(wrapper?.find('[role="alert"]').text()).toContain('Something went wrong.')
  })

  it('tells screen readers that the sign-in is in progress', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(() => new Promise<Response>(() => {})),
    )
    ;({ wrapper } = await mountApp('/auth?code=one-time'))
    await flushPromises()

    expect(wrapper.find('[role="status"]').text()).toContain('Signing you in…')
  })
})
