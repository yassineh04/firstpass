import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'

import AppSwitch from '@/components/AppSwitch.vue'

const texts = { label: 'Reviews for octo-org/api', onText: 'On', offText: 'Off' }

describe('AppSwitch', () => {
  it('is a named switch that shows its state in words and asks for the other state', async () => {
    const wrapper = mount(AppSwitch, { props: { ...texts, checked: false } })
    const button = wrapper.get('button')

    expect(button.attributes('role')).toBe('switch')
    expect(button.attributes('aria-checked')).toBe('false')
    expect(button.attributes('aria-label')).toBe('Reviews for octo-org/api')
    expect(button.text()).toBe('Off')

    await button.trigger('click')
    expect(wrapper.emitted('change')).toEqual([[true]])

    await wrapper.setProps({ checked: true })
    expect(button.attributes('aria-checked')).toBe('true')
    expect(button.text()).toBe('On')
  })

  it('stays focusable when unavailable, explains why and asks for nothing', async () => {
    const wrapper = mount(AppSwitch, {
      props: {
        ...texts,
        checked: false,
        disabled: true,
        description: 'Only admins can change this.',
      },
    })
    const button = wrapper.get('button')

    expect(button.attributes('disabled')).toBeUndefined()
    expect(button.attributes('aria-disabled')).toBe('true')
    const description = wrapper.get(`#${button.attributes('aria-describedby')}`)
    expect(description.text()).toBe('Only admins can change this.')

    await button.trigger('click')
    expect(wrapper.emitted('change')).toBeUndefined()
  })

  it('ignores clicks while a change is being saved', async () => {
    const wrapper = mount(AppSwitch, { props: { ...texts, checked: false, busy: true } })

    await wrapper.get('button').trigger('click')

    expect(wrapper.get('button').attributes('aria-disabled')).toBe('true')
    expect(wrapper.emitted('change')).toBeUndefined()
  })

  it('has no description link when there is nothing to explain', () => {
    const wrapper = mount(AppSwitch, { props: { ...texts, checked: true } })

    expect(wrapper.get('button').attributes('aria-describedby')).toBeUndefined()
    expect(wrapper.get('button').attributes('aria-disabled')).toBeUndefined()
  })
})
