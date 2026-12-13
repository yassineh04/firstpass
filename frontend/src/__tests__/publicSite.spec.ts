import { flushPromises, type VueWrapper } from '@vue/test-utils'
import { afterEach, describe, expect, it, vi } from 'vitest'

import { readConfig } from '@/appConfig'
import { leaveTo } from '@/browser'

import { mountApp } from './mountApp'

vi.mock('@/browser', () => ({ leaveTo: vi.fn() }))
vi.mock('@/config', () => ({ config: readConfig({ VITE_PUBLIC_ONLY: 'true' }) }))

describe('the public site', () => {
  let wrapper: VueWrapper | undefined

  afterEach(() => {
    wrapper?.unmount()
    wrapper = undefined
    vi.mocked(leaveTo).mockReset()
    vi.unstubAllGlobals()
  })

  it('says where the dashboard runs instead of offering a sign-in', async () => {
    ;({ wrapper } = await mountApp('/'))

    expect(wrapper.text()).toContain('For now, the dashboard runs on your own computer')
    const readme = wrapper.findAll('a').find((link) => link.text().startsWith('How to run'))
    expect(readme?.attributes('href')).toBe('https://github.com/yassineh04/firstpass#readme')
    expect(wrapper.findAll('button').map((button) => button.text())).not.toContain(
      'Sign in with GitHub',
    )
  })

  it('leads home from a page that needs the API, and never calls it', async () => {
    const fetch = vi.fn<typeof globalThis.fetch>()
    vi.stubGlobal('fetch', fetch)

    for (const path of ['/repos', '/repos/201/settings', '/reviews/run-1', '/auth?code=x']) {
      const mounted = await mountApp(path)
      await flushPromises()
      expect(mounted.router.currentRoute.value.name).toBe('home')
      mounted.wrapper.unmount()
    }
    expect(fetch).not.toHaveBeenCalled()
    expect(leaveTo).not.toHaveBeenCalled()
  })

  it('still opens how FirstPass works, in French too', async () => {
    ;({ wrapper } = await mountApp('/how-it-works', 'fr'))

    expect(wrapper.get('h1').text()).toBe('Comment fonctionne FirstPass')
  })
})
