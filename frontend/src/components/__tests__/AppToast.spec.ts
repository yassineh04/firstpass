import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'

import AppToast from '@/components/AppToast.vue'

describe('AppToast', () => {
  it('keeps an empty live region ready, so the first message is read too', () => {
    const wrapper = mount(AppToast, { props: { dismissLabel: 'Dismiss' } })

    const region = wrapper.get('[role="status"]')
    expect(region.attributes('aria-live')).toBe('polite')
    expect(region.text()).toBe('')
  })

  it('shows a message until it is dismissed', async () => {
    const wrapper = mount(AppToast, {
      props: { dismissLabel: 'Dismiss', message: 'Reviews are on.', tone: 'error' },
    })

    expect(wrapper.get('[role="status"]').text()).toContain('Reviews are on.')
    await wrapper.get('button').trigger('click')
    expect(wrapper.emitted('dismiss')).toHaveLength(1)
  })
})
