import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'

import ChartWithTable from '@/components/ChartWithTable.vue'
import { createAppI18n } from '@/i18n'

function mountChart(locale: 'en' | 'fr' = 'en') {
  return mount(ChartWithTable, {
    props: { title: 'Reviews per week', summary: '12 reviews over these 4 weeks.' },
    slots: { chart: '<p>the bars</p>', table: '<table><caption>the data</caption></table>' },
    global: { plugins: [createAppI18n(locale)] },
  })
}

describe('ChartWithTable', () => {
  it('names the chart with a heading and says in words what it shows', () => {
    const wrapper = mountChart()

    const heading = wrapper.get('h3')
    expect(heading.text()).toBe('Reviews per week')
    expect(wrapper.get('section').attributes('aria-labelledby')).toBe(heading.attributes('id'))
    expect(wrapper.get('h3 + p').text()).toBe('12 reviews over these 4 weeks.')
  })

  it('hides the drawing from screen readers, which get the summary and the table instead', () => {
    const wrapper = mountChart()

    expect(wrapper.get('[aria-hidden="true"]').text()).toBe('the bars')
    const details = wrapper.get('details')
    expect(details.get('summary').text()).toBe('Show the data of “Reviews per week” as a table')
    expect(details.get('table caption').text()).toBe('the data')
  })

  it('offers the table in French too', () => {
    expect(mountChart('fr').get('summary').text()).toBe(
      'Afficher les données de « Reviews per week » dans un tableau',
    )
  })
})
