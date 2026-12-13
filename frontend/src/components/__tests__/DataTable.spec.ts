import { mount } from '@vue/test-utils'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { h } from 'vue'

import DataTable from '@/components/DataTable.vue'

interface Fruit {
  id: number
  name: string
  colour: string
}

const rows: Fruit[] = [
  { id: 1, name: 'Apple', colour: 'Red' },
  { id: 2, name: 'Lime', colour: 'Green' },
]

function mountTable(wide: boolean) {
  vi.stubGlobal(
    'matchMedia',
    vi.fn(() => ({ matches: wide, addEventListener: vi.fn(), removeEventListener: vi.fn() })),
  )
  return mount(DataTable<Fruit>, {
    props: {
      caption: 'Fruits',
      columns: [
        { key: 'name', label: 'Name' },
        { key: 'colour', label: 'Colour' },
      ],
      rows,
      rowKey: (row: Fruit) => row.id,
    },
    slots: {
      name: ({ row }: { row: Fruit }) => h('span', row.name),
      colour: ({ row }: { row: Fruit }) => h('span', row.colour),
    },
  })
}

describe('DataTable', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('is a table with a caption, column headers and row headers on a wide screen', () => {
    const wrapper = mountTable(true)

    expect(wrapper.get('caption').text()).toBe('Fruits')
    expect(wrapper.findAll('thead th').map((th) => [th.attributes('scope'), th.text()])).toEqual([
      ['col', 'Name'],
      ['col', 'Colour'],
    ])
    expect(wrapper.findAll('tbody th').map((th) => [th.attributes('scope'), th.text()])).toEqual([
      ['row', 'Apple'],
      ['row', 'Lime'],
    ])
    expect(wrapper.findAll('tbody td').map((td) => td.text())).toEqual(['Red', 'Green'])
    expect(wrapper.find('ul').exists()).toBe(false)
  })

  it('is a named list of cards on a narrow screen, each value under its label', () => {
    const wrapper = mountTable(false)

    expect(wrapper.find('table').exists()).toBe(false)
    expect(wrapper.get('ul').attributes('aria-label')).toBe('Fruits')
    const cards = wrapper.findAll('li')
    expect(cards).toHaveLength(2)
    expect(cards[1]?.findAll('dt').map((dt) => dt.text())).toEqual(['Name', 'Colour'])
    expect(cards[1]?.findAll('dd').map((dd) => dd.text())).toEqual(['Lime', 'Green'])
  })
})
