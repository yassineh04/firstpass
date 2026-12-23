import { flushPromises, type VueWrapper } from '@vue/test-utils'
import { afterEach, describe, expect, it } from 'vitest'

import { mountApp } from '@/__tests__/mountApp'

describe('HowItWorksPage', () => {
  let wrapper: VueWrapper | undefined

  afterEach(() => {
    wrapper?.unmount()
    wrapper = undefined
  })

  it.each(['en', 'fr'] as const)(
    'shows every section with a heading, without a missing text, in %s',
    async (locale) => {
      ;({ wrapper } = await mountApp('/how-it-works', locale))
      await flushPromises()

      expect(wrapper.findAll('main h1')).toHaveLength(1)
      expect(wrapper.findAll('main section h2')).toHaveLength(5)
      for (const section of wrapper.findAll('main section')) {
        const heading = section.find('h2')
        expect(section.attributes('aria-labelledby')).toBe(heading.attributes('id'))
      }
      expect(wrapper.find('main').text()).not.toContain('pages.howItWorks')
    },
  )

  it('says what is sent to the AI and what is kept', async () => {
    ;({ wrapper } = await mountApp('/how-it-works'))
    await flushPromises()

    const text = wrapper.find('main').text()
    expect(text).toContain('cut to 2,000 characters')
    expect(text).toContain('Google may use what is sent to improve its products')
    expect(text).toContain('for 180 days')
    expect(text).toContain('for 120 days: how many reviews ran')
    expect(text).toContain('it is never stored')
  })

  it.each(['en', 'fr'] as const)(
    'lists the pull request commands that its replies link to, in %s',
    async (locale) => {
      ;({ wrapper } = await mountApp('/how-it-works', locale))
      await flushPromises()

      const text = wrapper.find('main').text()
      for (const name of ['review', 'pause', 'resume', 'help']) {
        expect(text).toContain(`/firstpass ${name}`)
      }
    },
  )
})
