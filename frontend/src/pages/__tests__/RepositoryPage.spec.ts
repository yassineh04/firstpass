import { flushPromises } from '@vue/test-utils'
import { afterEach, describe, expect, it, vi } from 'vitest'

import {
  fakeFetch,
  type FakeRoute,
  repository,
  review,
  settingsView,
} from '../../__tests__/fakeApi'
import { mountApp } from '../../__tests__/mountApp'
import { jsonAnswer, signIn } from '../../__tests__/signIn'

const repo = repository({ private: true, enabled: true })

function reviewsApi(extra: Record<string, FakeRoute> = {}) {
  return fakeFetch({
    'GET /api/v1/repos/201/reviews': () =>
      jsonAnswer(200, { repository: repo, reviews: [review()], next: null }),
    'GET /api/v1/repos/201/settings': () => jsonAnswer(200, settingsView({ repository: repo })),
    ...extra,
  })
}

async function open(path: string, api: ReturnType<typeof fakeFetch>) {
  const mounted = await mountApp(path, 'en', async () => {
    await signIn()
    vi.stubGlobal('fetch', api.fetch)
  })
  await flushPromises()
  return mounted
}

describe('RepositoryPage', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    document.body.innerHTML = ''
  })

  it('names the repository once its reviews arrive, and lists them', async () => {
    const { wrapper } = await open('/repos/201', reviewsApi())

    expect(wrapper.get('h1').text()).toBe('octo-org/api')
    expect(wrapper.text()).toContain('Private · Reviews on · Your access: Admin')
    const selected = wrapper.get('[role="tab"][aria-selected="true"]')
    expect(selected.text()).toBe('Reviews')
    const panel = wrapper.get('[role="tabpanel"]')
    expect(panel.text()).toContain('Pull request #12')
    expect(panel.text()).toContain('Published')
    expect(panel.text()).toContain('3 as comments, 1 in the summary')
    expect(panel.get('a[href="https://github.com/octo-org/api/pull/12"]').text()).toBe(
      '#12 on GitHub',
    )
    expect(panel.text()).toContain('End of the list: 1 review.')
  })

  it('keeps the focus on the tabs when another tab opens', async () => {
    const { wrapper, router } = await open('/repos/201', reviewsApi())
    const settingsTab = wrapper.findAll<HTMLElement>('[role="tab"]')[1]
    settingsTab?.element.focus()

    await settingsTab?.trigger('keydown', { key: ' ' })
    // The settings tab is loaded on demand: wait for the navigation to end.
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('repository-settings'))
    await flushPromises()

    expect(document.activeElement?.textContent?.trim()).toBe('Settings')
    expect(wrapper.get('[role="tab"][aria-selected="true"]').text()).toBe('Settings')
  })

  it('opens a review from the list', async () => {
    const api = reviewsApi({
      'GET /api/v1/reviews/run-1': () =>
        jsonAnswer(200, { repository: repo, review: review(), findings: [] }),
    })
    const { wrapper, router } = await open('/repos/201', api)

    await wrapper.get('[data-review-link]').trigger('click')
    await flushPromises()
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/reviews/run-1'))
  })

  it('loads more reviews, then says when the list ends, even after a full page', async () => {
    const api = reviewsApi({
      'GET /api/v1/repos/201/reviews': () =>
        jsonAnswer(200, { repository: repo, reviews: [review()], next: 'page-2' }),
      'GET /api/v1/repos/201/reviews?cursor=page-2': () =>
        jsonAnswer(200, {
          repository: repo,
          reviews: [review({ runId: 'run-2', pullRequest: 11 })],
          next: 'page-3',
        }),
      'GET /api/v1/repos/201/reviews?cursor=page-3': () =>
        jsonAnswer(200, { repository: repo, reviews: [], next: null }),
    })
    const { wrapper } = await open('/repos/201', api)
    const more = () =>
      wrapper.findAll('button').find((button) => button.text() === 'Load more reviews')

    await more()?.trigger('click')
    await flushPromises()

    expect(wrapper.findAll('[data-review-link]').map((link) => link.text())).toEqual([
      'Pull request #12',
      'Pull request #11',
    ])
    expect(document.activeElement?.textContent?.trim()).toBe('Pull request #11')

    await more()?.trigger('click')
    await flushPromises()

    expect(more()).toBeUndefined()
    expect(document.activeElement?.textContent?.trim()).toBe('End of the list: 2 reviews.')
  })

  it('keeps the reviews shown when a next page fails, and says why', async () => {
    const api = reviewsApi({
      'GET /api/v1/repos/201/reviews': () =>
        jsonAnswer(200, { repository: repo, reviews: [review()], next: 'page-2' }),
      'GET /api/v1/repos/201/reviews?cursor=page-2': () =>
        jsonAnswer(400, { status: 400, code: 'invalid_cursor' }),
    })
    const { wrapper } = await open('/repos/201', api)

    await wrapper
      .findAll('button')
      .find((button) => button.text() === 'Load more reviews')
      ?.trigger('click')
    await flushPromises()

    expect(wrapper.findAll('[data-review-link]')).toHaveLength(1)
    expect(wrapper.text()).toContain('This page of reviews is no longer available.')
  })

  it('explains a repository without reviews, and a failed load', async () => {
    const empty = reviewsApi({
      'GET /api/v1/repos/201/reviews': () =>
        jsonAnswer(200, { repository: repo, reviews: [], next: null }),
    })
    const { wrapper } = await open('/repos/201', empty)
    expect(wrapper.text()).toContain('No review yet')

    document.body.innerHTML = ''
    const failing = reviewsApi({
      'GET /api/v1/repos/201/reviews': () => jsonAnswer(404, { status: 404, code: 'not_found' }),
    })
    const failed = await open('/repos/201', failing)
    expect(failed.wrapper.get('h1').text()).toBe('Repository')
    expect(failed.wrapper.get('[role="alert"]').text()).toContain('This item does not exist')
  })
})
