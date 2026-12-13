import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'

import App from '@/App.vue'
import { type AppLocale, createAppI18n } from '@/i18n'
import { createAppRouter } from '@/router'

/**
 * Mounts the whole app on a route, with real routes, guards and translations, attached to the DOM.
 * `prepare` runs before the first navigation, for instance to sign in.
 */
export async function mountApp(
  path = '/',
  locale: AppLocale = 'en',
  prepare: () => void | Promise<void> = () => {},
) {
  const pinia = createPinia()
  setActivePinia(pinia)
  await prepare()
  const i18n = createAppI18n(locale)
  const router = createAppRouter(createMemoryHistory())
  await router.push(path)
  await router.isReady()

  const wrapper = mount(App, {
    global: { plugins: [pinia, i18n, router] },
    attachTo: document.body,
  })
  return { wrapper, router, i18n, pinia }
}
