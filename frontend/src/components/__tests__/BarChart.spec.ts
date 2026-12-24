import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'

import BarChart from '@/components/BarChart.vue'
import type { Bar } from '@/components/barChart'

const bars: Bar[] = [
  { key: 'a', label: 'Dec 3 – 9', value: 2, text: '2' },
  { key: 'b', label: 'Dec 10 – 16', value: 8, text: '8' },
  { key: 'c', label: 'Dec 17 – 23', value: 0, text: '0' },
]

describe('BarChart', () => {
  it('draws one row per bar with its label and value, the longest bar at full length', () => {
    const wrapper = mount(BarChart, { props: { bars } })

    const rows = wrapper
      .findAll('li')
      .map((row) => row.findAll(':scope > span').map((cell) => cell.text()))
    expect(rows).toEqual([
      ['Dec 3 – 9', '', '2'],
      ['Dec 10 – 16', '', '8'],
      ['Dec 17 – 23', '', '0'],
    ])
    const widths = wrapper.findAll('[data-bar]').map((bar) => bar.attributes('style'))
    expect(widths).toEqual(['width: 25%;', 'width: 100%;', 'width: 0%;'])
  })

  it('keeps a sliver of any bar above zero, so a small value never looks like none', () => {
    const wrapper = mount(BarChart, { props: { bars } })

    const classes = wrapper.findAll('[data-bar]').map((bar) => bar.classes('min-w-0.5'))
    expect(classes).toEqual([true, true, false])
  })

  it('draws every bar empty when every value is zero', () => {
    const wrapper = mount(BarChart, {
      props: { bars: [{ key: 'a', label: 'Bug', value: 0, text: '0' }] },
    })

    expect(wrapper.get('[data-bar]').attributes('style')).toBe('width: 0%;')
  })

  it('lets a slot draw the labels', () => {
    const wrapper = mount(BarChart, {
      props: { bars },
      slots: { label: '<template #label="{ bar }"><em>{{ bar.key }}</em></template>' },
    })

    expect(wrapper.findAll('em').map((label) => label.text())).toEqual(['a', 'b', 'c'])
  })
})
