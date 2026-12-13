import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { createMemoryHistory } from 'vue-router'

import { signIn } from '@/__tests__/signIn'
import { leaveTo } from '@/browser'
import { createAppI18n } from '@/i18n'
import HomePage from '@/pages/HomePage.vue'
import { createAppRouter } from '@/router'

vi.mock('@/browser', () => ({ leaveTo: vi.fn() }))
vi.mock('@/config', () => ({
  config: {
    apiBaseUrl: 'http://127.0.0.1:8081',
    installUrl: 'https://github.com/apps/firstpass-dev/installations/new',
  },
}))

async function mountHome(prepare: () => void | Promise<void> = () => {}) {
  setActivePinia(createPinia())
  await prepare()
  const router = createAppRouter(createMemoryHistory())
  await router.push('/')
  return mount(HomePage, { global: { plugins: [createAppI18n('en'), router] } })
}

describe('HomePage', () => {
  afterEach(() => {
    vi.mocked(leaveTo).mockReset()
  })

  it('links to the install page of the GitHub App and to the transparency page', async () => {
    const wrapper = await mountHome()

    const install = wrapper.find('a[href^="https://github.com"]')
    expect(install.text()).toBe('Install the GitHub App')
    expect(install.attributes('href')).toBe(
      'https://github.com/apps/firstpass-dev/installations/new',
    )
    expect(wrapper.find('a[href="/how-it-works"]').exists()).toBe(true)
  })

  it('starts the sign-in from the home page', async () => {
    const wrapper = await mountHome()

    await wrapper.find('button').trigger('click')

    expect(leaveTo).toHaveBeenCalledWith(
      'http://127.0.0.1:8081/api/v1/auth/login?returnTo=%2Frepos',
    )
  })

  it('offers the repositories instead of the sign-in when signed in', async () => {
    const wrapper = await mountHome(() => signIn())

    expect(wrapper.find('button').exists()).toBe(false)
    expect(wrapper.find('a[href="/repos"]').text()).toBe('Go to my repositories')
  })
})
