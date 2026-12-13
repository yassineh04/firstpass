import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'
import { createMemoryHistory, createRouter } from 'vue-router'

import AppButton from '@/components/AppButton.vue'

const router = createRouter({
  history: createMemoryHistory(),
  routes: [{ path: '/:any(.*)*', component: { render: () => null } }],
})

function mountButton(props: Record<string, unknown> = {}) {
  return mount(AppButton, {
    props,
    slots: { default: 'Label' },
    global: { plugins: [router] },
  })
}

describe('AppButton', () => {
  it('is a native button that does not submit forms by default', () => {
    const button = mountButton().find('button')

    expect(button.attributes('type')).toBe('button')
    expect(button.text()).toBe('Label')
  })

  it('is a link to another site with href', () => {
    const link = mountButton({ href: 'https://github.com/apps/x/installations/new' }).find('a')

    expect(link.attributes('href')).toBe('https://github.com/apps/x/installations/new')
  })

  it('is a link to a dashboard page with to', () => {
    const link = mountButton({ to: '/repos' }).find('a')

    expect(link.attributes('href')).toBe('/repos')
  })
})
