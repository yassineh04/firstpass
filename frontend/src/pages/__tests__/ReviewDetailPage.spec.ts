import { flushPromises } from '@vue/test-utils'
import { afterEach, describe, expect, it, vi } from 'vitest'

import type { Finding } from '@/api/types'

import { fakeFetch, finding, repository, review } from '../../__tests__/fakeApi'
import { mountApp } from '../../__tests__/mountApp'
import { jsonAnswer, signIn } from '../../__tests__/signIn'

async function openReview(findings: Finding[], status = 200) {
  const api = fakeFetch({
    'GET /api/v1/reviews/run-1': () =>
      status === 200
        ? jsonAnswer(200, { repository: repository(), review: review(), findings })
        : jsonAnswer(status, { status, code: 'not_found' }),
  })
  const mounted = await mountApp('/reviews/run-1', 'en', async () => {
    await signIn()
    vi.stubGlobal('fetch', api.fetch)
  })
  await flushPromises()
  return mounted
}

describe('ReviewDetailPage', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    document.body.innerHTML = ''
  })

  it('shows what the review was, with a way back to the reviews of the repository', async () => {
    const { wrapper } = await openReview([])

    expect(wrapper.get('h1').text()).toBe('Review of pull request #12')
    const back = wrapper.findAll('a').find((link) => link.text().startsWith('Back to'))
    expect(back?.text()).toBe('Back to the reviews of octo-org/api')
    expect(back?.attributes('href')).toBe('/repos/201')
    const facts = Object.fromEntries(
      wrapper.findAll('dt').map((dt, index) => [dt.text(), wrapper.findAll('dd')[index]?.text()]),
    )
    expect(facts).toMatchObject({
      Commit: '0123456',
      Trigger: 'Pull request opened',
      Outcome: 'Published',
      Files: '4 reviewed, 1 skipped',
      Models: 'gemini-2.5-flash: 2 calls, 10,200 tokens',
    })
    expect(facts.Started).toContain('(took 41.3 s)')
    expect(wrapper.text()).toContain('No findings in this review.')
  })

  it('groups the findings by file, each with its severity in words, lines and link', async () => {
    const { wrapper } = await openReview([
      finding(),
      finding({
        index: 1,
        path: 'src/db.ts',
        line: 30,
        startLine: 28,
        severity: 'CRITICAL',
        category: 'SECURITY',
        title: 'The query is built from user input',
        inline: false,
        suggestion: 'db.query(sql, [id])',
      }),
      finding({ index: 2, line: 40, severity: 'NIT', title: 'A shorter name reads better' }),
    ])

    expect(wrapper.findAll('h3').map((h3) => h3.text())).toEqual(['src/app.ts', 'src/db.ts'])
    expect(wrapper.findAll('h4').map((h4) => h4.text())).toEqual([
      'The total ignores refunds',
      'A shorter name reads better',
      'The query is built from user input',
    ])
    expect(
      wrapper
        .findAll('article')
        .map((article) => wrapper.get(`#${article.attributes('aria-labelledby')}`).text()),
    ).toEqual([
      'The total ignores refunds',
      'A shorter name reads better',
      'The query is built from user input',
    ])
    const critical = wrapper.findAll('article')[2]
    expect(critical?.text()).toContain('Critical')
    expect(critical?.text()).toContain('Security')
    expect(critical?.text()).toContain('Lines 28 to 30')
    expect(critical?.text()).toContain('In the review summary')
    expect(critical?.get('pre').text()).toBe('db.query(sql, [id])')
    expect(wrapper.findAll('article')[0]?.text()).toContain('Line 14')
    expect(wrapper.findAll('article')[0]?.text()).toContain('Posted as a comment on the line')
    expect(wrapper.findAll('article')[0]?.get('a').text()).toBe('src/app.ts, line 14, on GitHub')
  })

  it('shows the text of the model as it is, never as HTML', async () => {
    const { wrapper } = await openReview([
      finding({ body: '<img src=x onerror="alert(1)"> **bold**', title: '<b>title</b>' }),
    ])

    const article = wrapper.get('article')
    expect(article.find('img').exists()).toBe(false)
    expect(article.find('b').exists()).toBe(false)
    expect(article.text()).toContain('<img src=x onerror="alert(1)"> **bold**')
  })

  it('explains a review that cannot be shown', async () => {
    const { wrapper } = await openReview([], 404)

    expect(wrapper.get('h1').text()).toBe('Review')
    expect(wrapper.get('[role="alert"]').text()).toContain('This item does not exist')
  })
})
