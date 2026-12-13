import { flushPromises, mount } from '@vue/test-utils'
import { afterEach, describe, expect, it } from 'vitest'
import { defineComponent, h } from 'vue'
import { createMemoryHistory, createRouter, RouterView } from 'vue-router'

import AppTabs from '@/components/AppTabs.vue'

const Panel = (text: string) => defineComponent({ render: () => h('p', text) })

async function mountTabs(path = '/one') {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/one', name: 'one', component: Panel('First panel') },
      { path: '/two', name: 'two', component: Panel('Second panel') },
      { path: '/three', name: 'three', component: Panel('Third panel') },
    ],
  })
  await router.push(path)
  const wrapper = mount(AppTabs, {
    props: {
      label: 'Sections',
      tabs: [
        { name: 'one', label: 'One', to: '/one' },
        { name: 'two', label: 'Two', to: '/two' },
        { name: 'three', label: 'Three', to: '/three' },
      ],
    },
    slots: { default: () => h(RouterView) },
    global: { plugins: [router] },
    attachTo: document.body,
  })
  await flushPromises()
  return { wrapper, router }
}

describe('AppTabs', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('marks the tab of the current route as selected, the only one reached with Tab', async () => {
    const { wrapper } = await mountTabs('/two')

    expect(wrapper.get('[role="tablist"]').attributes('aria-label')).toBe('Sections')
    const tabs = wrapper.findAll('[role="tab"]')
    expect(
      tabs.map((tab) => [tab.text(), tab.attributes('aria-selected'), tab.attributes('tabindex')]),
    ).toEqual([
      ['One', 'false', '-1'],
      ['Two', 'true', '0'],
      ['Three', 'false', '-1'],
    ])
    const panel = wrapper.get('[role="tabpanel"]')
    expect(panel.attributes('aria-labelledby')).toBe(tabs[1]?.attributes('id'))
    expect(tabs[1]?.attributes('aria-controls')).toBe(panel.attributes('id'))
    expect(panel.text()).toBe('Second panel')
  })

  it('moves the focus with the arrow keys, Home and End, without opening the tab', async () => {
    const { wrapper, router } = await mountTabs('/one')
    const tabs = wrapper.findAll<HTMLElement>('[role="tab"]')
    const focused = () => document.activeElement?.textContent?.trim()

    await tabs[0]?.trigger('keydown', { key: 'ArrowRight' })
    expect(focused()).toBe('Two')
    await tabs[1]?.trigger('keydown', { key: 'End' })
    expect(focused()).toBe('Three')
    await tabs[2]?.trigger('keydown', { key: 'ArrowRight' })
    expect(focused()).toBe('One')
    await tabs[0]?.trigger('keydown', { key: 'ArrowLeft' })
    expect(focused()).toBe('Three')
    await tabs[2]?.trigger('keydown', { key: 'Home' })
    expect(focused()).toBe('One')

    expect(router.currentRoute.value.name).toBe('one')
  })

  it('opens the focused tab with Space or a click', async () => {
    const { wrapper, router } = await mountTabs('/one')

    await wrapper.findAll('[role="tab"]')[2]?.trigger('keydown', { key: ' ' })
    await flushPromises()
    expect(router.currentRoute.value.name).toBe('three')
    expect(wrapper.get('[role="tabpanel"]').text()).toBe('Third panel')

    await wrapper.findAll('[role="tab"]')[1]?.trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.name).toBe('two')
  })
})
