import { DOMWrapper, flushPromises } from '@vue/test-utils'
import { afterEach, describe, expect, it, vi } from 'vitest'

import type { AppLocale } from '@/i18n'

import { fakeFetch, type FakeRoute, metricsDays, metricsView, usage } from '../../__tests__/fakeApi'
import { mountApp } from '../../__tests__/mountApp'
import { jsonAnswer, signIn } from '../../__tests__/signIn'

/** Intl puts thin and no-break spaces in date ranges and percentages; tests read plain spaces. */
const plain = (text: string | undefined) => text?.replace(/\s/g, ' ')

const twelveWeeks = metricsView({ from: '2026-09-30', days: metricsDays('2026-09-30', 84) })

function metricsApi(extra: Record<string, FakeRoute> = {}) {
  return fakeFetch({
    'GET /api/v1/repos/201/metrics?days=28': () => jsonAnswer(200, metricsView()),
    'GET /api/v1/usage': () =>
      jsonAnswer(200, [usage({ installationId: 999, account: 'other-org' }), usage()]),
    ...extra,
  })
}

async function open(api: ReturnType<typeof fakeFetch>, locale: AppLocale = 'en') {
  const mounted = await mountApp('/repos/201/metrics', locale, async () => {
    await signIn()
    vi.stubGlobal('fetch', api.fetch)
  })
  await flushPromises()
  return mounted
}

/** What `get` finds: a wrapper of an element known to exist. */
type Found = Omit<DOMWrapper<Element>, 'exists'>

/** An answer that waits until the test releases it. */
function later() {
  let release: (answer: Response) => void = () => {}
  const answer = new Promise<Response>((resolve) => {
    release = resolve
  })
  return { answer, release }
}

/** The term and descriptions of each group of a description list. */
function facts(list: Found) {
  return Object.fromEntries(
    list
      .findAll(':scope > div')
      .map((group) => [group.get('dt').text(), group.findAll('dd').map((dd) => plain(dd.text()))]),
  )
}

/** The chart sections by heading, each with its summary and the cards of its table. */
function charts(root: Found) {
  return root.findAll('section section').map((section) => ({
    title: section.get('h3').text(),
    summary: plain(section.get('h3 + p').text()),
    hidden: section.get('[aria-hidden="true"]').findAll('li').length,
    rows: section
      .get('details')
      .findAll('li')
      .map((card) => facts(card.get('dl'))),
  }))
}

function choose(root: Found, period: string) {
  const label = root.findAll('label').find((each) => each.text() === period)
  return label?.get('input').setValue(true)
}

describe('RepositoryMetricsTab', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    document.body.innerHTML = ''
  })

  it("shows today's quota of the repository's installation, and the totals of 4 weeks", async () => {
    const { wrapper } = await open(metricsApi())

    expect(wrapper.get('h1').text()).toBe('octo-org/api')
    expect(wrapper.get('[role="tab"][aria-selected="true"]').text()).toBe('Metrics')
    const panel = wrapper.get('[role="tabpanel"]')
    expect(panel.findAll('h2').map((heading) => heading.text())).toEqual(['Today', 'Activity'])
    expect(panel.text()).toContain('Reviews today: 3 of 20. The count starts again on')
    expect(panel.text()).toContain(
      'The daily limit counts the reviews of every repository of octo-org.',
    )
    expect(panel.text()).not.toContain('Daily limit reached')
    expect(panel.get('[data-meter]').attributes('style')).toBe('width: 15%;')

    expect(panel.get('legend').text()).toBe('Period')
    expect(
      panel
        .get<HTMLInputElement>('input[type="radio"]:checked')
        .element.parentElement?.textContent?.trim(),
    ).toBe('Last 4 weeks')
    expect(panel.get('[aria-live="polite"]').text()).toBe(
      'From Nov 26, 2026 to Dec 23, 2026, in UTC days.',
    )
    expect(facts(panel.get('[data-results] > dl'))).toEqual({
      Reviews: ['6'],
      'Average duration': ['38.3 s'],
      Findings: ['9', '7 as comments, 2 in the summary'],
      'Acceptance rate': ['75%', '3 accepted, 1 rejected'],
    })
  })

  it('draws each chart with a summary, and gives the same data in a table', async () => {
    const { wrapper } = await open(metricsApi())

    const [weekly, severities, categories] = charts(wrapper.get('[role="tabpanel"]'))
    expect(weekly?.title).toBe('Reviews per week')
    expect(weekly?.summary).toBe(
      '6 reviews over these 4 weeks; the busiest week, Dec 10 – 16, had 3.',
    )
    expect(weekly?.hidden).toBe(4)
    expect(weekly?.rows.map((row) => plain(row.Week?.[0]))).toEqual([
      'Nov 26 – Dec 2',
      'Dec 3 – 9',
      'Dec 10 – 16',
      'Dec 17 – 23',
    ])
    expect(weekly?.rows[1]?.['Average duration']).toEqual(['No review'])
    expect(weekly?.rows[2]).toMatchObject({
      Reviews: ['3'],
      'Average duration': ['40 s'],
      'Findings as comments': ['4'],
      'Findings in the summary': ['1'],
      Accepted: ['2'],
      Rejected: ['1'],
    })

    expect(severities?.title).toBe('Findings by severity')
    expect(severities?.summary).toBe('9 findings; the most frequent severity is Minor, with 4.')
    expect(severities?.rows).toEqual([
      { Severity: ['Critical'], Findings: ['1'], Share: ['11%'] },
      { Severity: ['Major'], Findings: ['3'], Share: ['33%'] },
      { Severity: ['Minor'], Findings: ['4'], Share: ['44%'] },
      { Severity: ['Nit'], Findings: ['1'], Share: ['11%'] },
    ])

    // Categories go from the most frequent; equal counts keep the order of the API.
    expect(categories?.summary).toBe('9 findings; the most frequent category is Bug, with 3.')
    expect(categories?.rows.map((row) => row.Category?.[0])).toEqual([
      'Bug',
      'Readability',
      'Tests',
      'Security',
      'Performance',
      'Reliability',
      'Maintainability',
    ])
    expect(categories?.hidden).toBe(7)
  })

  it('loads 12 weeks when asked, keeping the charts shown, dimmed, until they arrive', async () => {
    const slow = later()
    const api = metricsApi({ 'GET /api/v1/repos/201/metrics?days=84': () => slow.answer })
    const { wrapper } = await open(api)
    const results = () => wrapper.get('[data-results]')

    await choose(wrapper.get('[role="tabpanel"]'), 'Last 12 weeks')
    await flushPromises()

    expect(results().attributes('aria-busy')).toBe('true')
    expect(results().classes()).toContain('opacity-60')
    expect(wrapper.get('[aria-live="polite"]').text()).toContain('From Nov 26, 2026')

    slow.release(jsonAnswer(200, twelveWeeks))
    await flushPromises()

    expect(results().attributes('aria-busy')).toBe('false')
    expect(results().classes()).not.toContain('opacity-60')
    expect(wrapper.get('[aria-live="polite"]').text()).toBe(
      'From Sep 30, 2026 to Dec 23, 2026, in UTC days.',
    )
    expect(charts(wrapper.get('[role="tabpanel"]'))[0]?.hidden).toBe(12)
    expect(api.requests.map((request) => request.path)).toContain(
      '/api/v1/repos/201/metrics?days=84',
    )
  })

  it.each([
    ['an answer', () => jsonAnswer(200, twelveWeeks)],
    ['a failure', () => jsonAnswer(500, { status: 500, code: 'internal' })],
  ])('drops %s that comes after a newer request', async (_, stale) => {
    const slow = later()
    const api = metricsApi({ 'GET /api/v1/repos/201/metrics?days=84': () => slow.answer })
    const { wrapper } = await open(api)
    const panel = wrapper.get('[role="tabpanel"]')

    await choose(panel, 'Last 12 weeks')
    await choose(panel, 'Last 4 weeks')
    await flushPromises()
    slow.release(stale())
    await flushPromises()

    expect(wrapper.find('[role="alert"]').exists()).toBe(false)
    expect(wrapper.get('[aria-live="polite"]').text()).toContain('From Nov 26, 2026')
    expect(wrapper.get('[data-results]').attributes('aria-busy')).toBe('false')
  })

  it('explains a period without reviews, then one without findings or feedback', async () => {
    const idle = metricsView({
      days: metricsDays('2026-11-26', 28),
      totals: {
        ...metricsView().totals,
        reviews: 0,
        durationMsTotal: 0,
        findingsPosted: 0,
        findingsSummarized: 0,
        accepted: 0,
        rejected: 0,
        bySeverity: [],
        byCategory: [],
      },
    })
    const { wrapper } = await open(
      metricsApi({ 'GET /api/v1/repos/201/metrics?days=28': () => jsonAnswer(200, idle) }),
    )
    expect(wrapper.text()).toContain('No review in these 4 weeks')
    expect(wrapper.find('[data-results] > dl').exists()).toBe(false)

    document.body.innerHTML = ''
    const quiet = metricsView({
      totals: {
        ...metricsView().totals,
        findingsPosted: 0,
        findingsSummarized: 0,
        accepted: 0,
        rejected: 0,
        bySeverity: [{ severity: 'MAJOR', count: 0 }],
        byCategory: [{ category: 'BUG', count: 0 }],
      },
    })
    const second = await open(
      metricsApi({ 'GET /api/v1/repos/201/metrics?days=28': () => jsonAnswer(200, quiet) }),
    )
    const panel = second.wrapper.get('[role="tabpanel"]')
    expect(facts(panel.get('[data-results] > dl'))['Acceptance rate']).toEqual(['No feedback yet'])
    expect(charts(panel).map((chart) => chart.title)).toEqual(['Reviews per week'])
    expect(panel.text()).toContain(
      'No findings in these weeks, so there is no chart of severities or categories.',
    )
  })

  it('sums up a single review and a single finding in the singular', async () => {
    const single = metricsView({
      days: metricsDays('2026-11-26', 28, {
        '2026-12-20': { reviews: 1, durationMsTotal: 12_000, findingsPosted: 1 },
      }),
      totals: {
        ...metricsView().totals,
        reviews: 1,
        durationMsTotal: 12_000,
        findingsPosted: 1,
        findingsSummarized: 0,
        bySeverity: [{ severity: 'NIT', count: 1 }],
        byCategory: [{ category: 'TESTS', count: 1 }],
      },
    })
    const { wrapper } = await open(
      metricsApi({ 'GET /api/v1/repos/201/metrics?days=28': () => jsonAnswer(200, single) }),
    )

    expect(charts(wrapper.get('[role="tabpanel"]')).map((chart) => chart.summary)).toEqual([
      'One review over these 4 weeks, in the week of Dec 17 – 23.',
      'One finding, of severity Nit.',
      'One finding, about Tests.',
    ])
  })

  it('says when the daily limit is reached, and leaves out a quota it does not know', async () => {
    const full = await open(
      metricsApi({ 'GET /api/v1/usage': () => jsonAnswer(200, [usage({ reviews: 25 })]) }),
    )
    expect(full.wrapper.text()).toContain('Daily limit reached')
    expect(full.wrapper.get('[data-meter]').attributes('style')).toBe('width: 100%;')

    document.body.innerHTML = ''
    const unknown = await open(metricsApi({ 'GET /api/v1/usage': () => jsonAnswer(200, []) }))
    const headings = unknown.wrapper.get('[role="tabpanel"]').findAll('h2')
    expect(headings.map((heading) => heading.text())).toEqual(['Activity'])
  })

  it('says why the metrics did not load, and loads them again', async () => {
    let calls = 0
    const api = metricsApi({
      'GET /api/v1/repos/201/metrics?days=28': () =>
        ++calls === 1
          ? jsonAnswer(404, { status: 404, code: 'not_found' })
          : jsonAnswer(200, metricsView()),
    })
    const { wrapper } = await open(api)

    expect(wrapper.get('[role="alert"]').text()).toContain('This item does not exist')
    await wrapper
      .findAll('button')
      .find((button) => button.text() === 'Try again')
      ?.trigger('click')
    await flushPromises()

    expect(wrapper.find('[role="alert"]').exists()).toBe(false)
    expect(charts(wrapper.get('[role="tabpanel"]'))).toHaveLength(3)
  })

  it('speaks French', async () => {
    const { wrapper } = await open(metricsApi(), 'fr')

    expect(wrapper.get('[role="tab"][aria-selected="true"]').text()).toBe('Métriques')
    const [weekly] = charts(wrapper.get('[role="tabpanel"]'))
    expect(weekly?.summary).toBe(
      '6 revues en 4 semaines ; la semaine la plus chargée, 10–16 déc., en compte 3.',
    )
    expect(plain(wrapper.get('[aria-live="polite"]').text())).toBe(
      'Du 26 nov. 2026 au 23 déc. 2026, en jours UTC.',
    )
  })
})
