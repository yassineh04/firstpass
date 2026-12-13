import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'

import EmptyState from '@/components/EmptyState.vue'

describe('EmptyState', () => {
  it('says there is nothing yet, and offers the next step', () => {
    const wrapper = mount(EmptyState, {
      props: { title: 'No installation yet', message: 'Install the app first.' },
      slots: { default: '<a href="https://example.test">Install</a>' },
    })

    expect(wrapper.text()).toContain('No installation yet')
    expect(wrapper.text()).toContain('Install the app first.')
    expect(wrapper.get('a').text()).toBe('Install')
  })

  it('can be a title alone', () => {
    const wrapper = mount(EmptyState, { props: { title: 'Nothing here' } })

    expect(wrapper.findAll('p')).toHaveLength(1)
    expect(wrapper.find('a').exists()).toBe(false)
  })
})
