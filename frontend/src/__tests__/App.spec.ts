import { flushPromises, type VueWrapper } from '@vue/test-utils'
import { afterEach, describe, expect, it, vi } from 'vitest'

import { leaveTo } from '@/browser'
import { useAuthStore } from '@/stores/auth'

import { mountApp } from './mountApp'
import { jsonAnswer, signIn } from './signIn'

vi.mock('@/browser', () => ({ leaveTo: vi.fn() }))

describe('App', () => {
  let wrapper: VueWrapper | undefined

  afterEach(() => {
    wrapper?.unmount()
    wrapper = undefined
    vi.mocked(leaveTo).mockReset()
    vi.unstubAllGlobals()
  })

  it('starts with the skip link, then the header, main and footer landmarks', async () => {
    ;({ wrapper } = await mountApp())

    expect(wrapper.find('a').text()).toBe('Skip to main content')
    expect(wrapper.find('header').exists()).toBe(true)
    expect(wrapper.find('header nav').attributes('aria-label')).toBe('Main')
    expect(wrapper.find('main#main-content').exists()).toBe(true)
    expect(wrapper.find('footer').exists()).toBe(true)
    expect(wrapper.findAll('h1')).toHaveLength(1)
  })

  it('moves focus to the main content when the skip link is activated', async () => {
    ;({ wrapper } = await mountApp())

    await wrapper.find('a').trigger('click')

    expect(document.activeElement).toBe(wrapper.find('main').element)
  })

  it('sets the page language and the tab title from the current locale', async () => {
    ;({ wrapper } = await mountApp('/', 'fr'))

    expect(document.documentElement.lang).toBe('fr')
    expect(document.title).toBe('Première revue de code par IA pour GitHub · FirstPass')
  })

  it('shows the not-found page for an unknown route', async () => {
    ;({ wrapper } = await mountApp('/does-not-exist'))
    await flushPromises()

    expect(wrapper.find('h1').text()).toBe('Page not found')
    expect(document.title).toBe('Page not found · FirstPass')
  })

  it('moves focus to the new page heading and announces it after an in-app navigation', async () => {
    let router
    ;({ wrapper, router } = await mountApp('/does-not-exist'))
    await flushPromises()

    await router.push('/how-it-works')
    await flushPromises()

    expect(document.activeElement).toBe(wrapper.find('h1').element)
    expect(wrapper.find('[aria-live="polite"]').text()).toBe('How FirstPass works')
  })

  it('sends a signed-out visitor of a protected page to sign in, then back to that page', async () => {
    let router
    ;({ wrapper, router } = await mountApp())

    await router.push('/repos')
    await flushPromises()

    expect(leaveTo).toHaveBeenCalledWith(
      'http://127.0.0.1:8081/api/v1/auth/login?returnTo=%2Frepos',
    )
    expect(router.currentRoute.value.path).toBe('/')
  })

  it('opens a protected page with a session, and shows who is signed in', async () => {
    ;({ wrapper } = await mountApp('/repos', 'en', () => signIn('octocat')))
    await flushPromises()

    expect(leaveTo).not.toHaveBeenCalled()
    expect(wrapper.find('h1').text()).toBe('My repositories')
    expect(wrapper.find('header').text()).toContain('Signed in as octocat')
    expect(wrapper.find('header nav').text()).toContain('My repositories')
  })

  it('signs out at the API, forgets the session and goes back home', async () => {
    let router
    ;({ wrapper, router } = await mountApp('/repos', 'en', () => signIn('octocat')))
    await flushPromises()
    const fetch = vi.fn<typeof globalThis.fetch>(async () => jsonAnswer(204))
    vi.stubGlobal('fetch', fetch)

    await wrapper
      .findAll('header button')
      .find((button) => button.text() === 'Sign out')
      ?.trigger('click')
    await flushPromises()

    expect(String(fetch.mock.calls[0]?.[0])).toBe('http://127.0.0.1:8081/api/v1/auth/logout')
    expect(useAuthStore().isSignedIn()).toBe(false)
    expect(router.currentRoute.value.path).toBe('/')
    expect(wrapper.find('header').text()).toContain('Sign in with GitHub')
  })
})
