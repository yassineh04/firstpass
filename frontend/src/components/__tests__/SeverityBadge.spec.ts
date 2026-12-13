import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'

import SeverityBadge from '@/components/SeverityBadge.vue'
import { createAppI18n } from '@/i18n'

describe('SeverityBadge', () => {
  it.each([
    ['CRITICAL', 'Critical', 'polygon'],
    ['MAJOR', 'Major', 'polygon'],
    ['MINOR', 'Minor', 'circle'],
    ['NIT', 'Nit', 'polygon'],
  ] as const)('shows %s with a word and a hidden shape', (severity, word, shape) => {
    const wrapper = mount(SeverityBadge, {
      props: { severity },
      global: { plugins: [createAppI18n('en')] },
    })

    expect(wrapper.text()).toBe(word)
    expect(wrapper.get('svg').attributes('aria-hidden')).toBe('true')
    expect(wrapper.find(`svg ${shape}`).exists()).toBe(true)
  })

  it('gives each severity its own shape', () => {
    const shapes = (['CRITICAL', 'MAJOR', 'MINOR', 'NIT'] as const).map((severity) =>
      mount(SeverityBadge, { props: { severity }, global: { plugins: [createAppI18n('en')] } })
        .get('svg')
        .html(),
    )

    expect(new Set(shapes).size).toBe(4)
  })
})
