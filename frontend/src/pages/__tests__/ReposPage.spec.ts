import { flushPromises } from '@vue/test-utils'
import { afterEach, describe, expect, it, vi } from 'vitest'

import { fakeFetch, type FakeRoute, installation, repository, usage } from '../../__tests__/fakeApi'
import { mountApp } from '../../__tests__/mountApp'
import { jsonAnswer, signIn } from '../../__tests__/signIn'

const publicRepo = repository()
const privateRepo = repository({ id: 202, fullName: 'octo-org/secret-sauce', private: true })
const readOnlyRepo = repository({ id: 203, fullName: 'octo-org/docs', permission: 'READ' })

/** The API of a user with one installation and three repositories, plus any extra routes. */
function dashboardApi(extra: Record<string, FakeRoute> = {}) {
  return fakeFetch({
    'GET /api/v1/installations': () => jsonAnswer(200, [installation()]),
    'GET /api/v1/usage': () => jsonAnswer(200, [usage()]),
    'GET /api/v1/installations/101/repos': () =>
      jsonAnswer(200, [publicRepo, privateRepo, readOnlyRepo]),
    ...extra,
  })
}

async function openRepos(api: ReturnType<typeof fakeFetch>) {
  const mounted = await mountApp('/repos', 'en', async () => {
    await signIn()
    vi.stubGlobal('fetch', api.fetch)
  })
  await flushPromises()
  return mounted
}

function switchFor(wrapper: Awaited<ReturnType<typeof mountApp>>['wrapper'], name: string) {
  return wrapper.get(`[role="switch"][aria-label="Reviews for ${name}"]`)
}

function patches(api: ReturnType<typeof fakeFetch>) {
  return api.requests.filter((request) => request.method === 'PATCH')
}

describe('ReposPage', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    document.body.innerHTML = ''
  })

  it('shows each installation with its usage today and its repositories', async () => {
    const api = dashboardApi({
      'GET /api/v1/installations/101/repos': () =>
        jsonAnswer(200, [
          publicRepo,
          { ...privateRepo, enabled: true, consent: { by: 'octocat', at: '2026-12-12T10:00:00Z' } },
          readOnlyRepo,
        ]),
    })
    const { wrapper } = await openRepos(api)

    expect(wrapper.get('h1').text()).toBe('My repositories')
    expect(wrapper.get('section h2').text()).toBe('octo-org')
    expect(wrapper.text()).toContain('Reviews today: 3 of 20.')
    expect(wrapper.text()).not.toContain('Daily limit reached')
    const cards = wrapper.findAll('li').filter((card) => card.find('dl').exists())
    expect(cards.map((card) => card.findAll('dd').map((dd) => dd.text().split('\n')[0]))).toEqual([
      ['octo-org/api', 'Public', 'Admin', 'Off'],
      ['octo-org/secret-sauce', 'Private', 'Admin', expect.stringContaining('On')],
      ['octo-org/docs', 'Public', 'Read', expect.stringContaining('Off')],
    ])
    expect(switchFor(wrapper, 'octo-org/secret-sauce').attributes('aria-checked')).toBe('true')
    expect(wrapper.text()).toContain('Use accepted by octocat on Dec 12, 2026.')
  })

  it('says when an installation is suspended or has used all its reviews of the day', async () => {
    const api = dashboardApi({
      'GET /api/v1/installations': () => jsonAnswer(200, [installation({ suspended: true })]),
      'GET /api/v1/usage': () => jsonAnswer(200, [usage({ reviews: 20 })]),
      'GET /api/v1/installations/101/repos': () => jsonAnswer(200, []),
    })
    const { wrapper } = await openRepos(api)

    expect(wrapper.text()).toContain('This installation is suspended on GitHub')
    expect(wrapper.text()).toContain('Daily limit reached')
    expect(wrapper.text()).toContain('No repository here')
  })

  it('explains that nothing is installed yet', async () => {
    const api = dashboardApi({
      'GET /api/v1/installations': () => jsonAnswer(200, []),
      'GET /api/v1/usage': () => jsonAnswer(200, []),
    })
    const { wrapper } = await openRepos(api)

    expect(wrapper.text()).toContain('No installation yet')
    expect(wrapper.find('section').exists()).toBe(false)
  })

  it('explains a failed load and loads again on request', async () => {
    let fail = true
    const api = dashboardApi({
      'GET /api/v1/installations': () =>
        fail
          ? jsonAnswer(500, { status: 500, code: 'internal_error' })
          : jsonAnswer(200, [installation()]),
    })
    const { wrapper } = await openRepos(api)

    const alert = wrapper.get('[role="alert"]')
    expect(alert.text()).toContain('Something went wrong at FirstPass.')
    fail = false
    await alert.get('button').trigger('click')
    await flushPromises()

    expect(wrapper.find('[role="alert"]').exists()).toBe(false)
    expect(wrapper.get('section h2').text()).toBe('octo-org')
  })

  it('turns a public repository on at once, and says so', async () => {
    const api = dashboardApi({
      'PATCH /api/v1/repos/201': () => jsonAnswer(200, { ...publicRepo, enabled: true }),
    })
    const { wrapper } = await openRepos(api)

    await switchFor(wrapper, 'octo-org/api').trigger('click')
    await flushPromises()

    expect(patches(api)).toEqual([
      { method: 'PATCH', path: '/api/v1/repos/201', body: { enabled: true, consent: false } },
    ])
    expect(switchFor(wrapper, 'octo-org/api').attributes('aria-checked')).toBe('true')
    const status = wrapper.findAll('[role="status"]').find((region) => region.text() !== '')
    expect(status?.text()).toContain('Reviews are on for octo-org/api.')

    await status?.get('button').trigger('click')
    expect(wrapper.text()).not.toContain('Reviews are on for octo-org/api.')
  })

  it('turns a repository off without asking', async () => {
    const enabled = { ...publicRepo, enabled: true }
    const api = dashboardApi({
      'GET /api/v1/installations/101/repos': () => jsonAnswer(200, [enabled]),
      'PATCH /api/v1/repos/201': () => jsonAnswer(200, publicRepo),
    })
    const { wrapper } = await openRepos(api)

    await switchFor(wrapper, 'octo-org/api').trigger('click')
    await flushPromises()

    expect(patches(api).map((request) => request.body)).toEqual([
      { enabled: false, consent: false },
    ])
    expect(wrapper.text()).toContain('Reviews are off for octo-org/api.')
  })

  it('asks for consent before turning a private repository on, and does nothing on Cancel', async () => {
    const api = dashboardApi()
    const { wrapper } = await openRepos(api)
    const dialog = wrapper.get('dialog').element as HTMLDialogElement

    await switchFor(wrapper, 'octo-org/secret-sauce').trigger('click')
    await flushPromises()

    expect(dialog.open).toBe(true)
    expect(wrapper.get('dialog h2').text()).toBe('Turn on reviews for octo-org/secret-sauce?')
    expect(wrapper.get('dialog').text()).toContain("on Gemini's free tier, Google may use them")
    await wrapper.get('dialog button[autofocus]').trigger('click')
    await flushPromises()

    expect(dialog.open).toBe(false)
    expect(patches(api)).toEqual([])
    expect(switchFor(wrapper, 'octo-org/secret-sauce').attributes('aria-checked')).toBe('false')
  })

  it('turns a private repository on with consent once its admin accepts', async () => {
    const api = dashboardApi({
      'PATCH /api/v1/repos/202': () =>
        jsonAnswer(200, {
          ...privateRepo,
          enabled: true,
          consent: { by: 'octocat', at: '2026-12-12T10:00:00Z' },
        }),
    })
    const { wrapper } = await openRepos(api)

    await switchFor(wrapper, 'octo-org/secret-sauce').trigger('click')
    await flushPromises()
    const accept = wrapper
      .findAll('dialog button')
      .find((button) => button.text() === 'Accept and turn on')
    await accept?.trigger('click')
    await flushPromises()

    expect(patches(api)).toEqual([
      { method: 'PATCH', path: '/api/v1/repos/202', body: { enabled: true, consent: true } },
    ])
    expect((wrapper.get('dialog').element as HTMLDialogElement).open).toBe(false)
    expect(switchFor(wrapper, 'octo-org/secret-sauce').attributes('aria-checked')).toBe('true')
    expect(wrapper.text()).toContain('Use accepted by octocat on Dec 12, 2026.')
  })

  it('lets only admins change a repository, and says why', async () => {
    const api = dashboardApi()
    const { wrapper } = await openRepos(api)
    const readOnly = switchFor(wrapper, 'octo-org/docs')

    expect(readOnly.attributes('aria-disabled')).toBe('true')
    expect(wrapper.get(`#${readOnly.attributes('aria-describedby')}`).text()).toBe(
      'Only an admin of this repository can turn reviews on or off.',
    )
    await readOnly.trigger('click')
    await flushPromises()

    expect(patches(api)).toEqual([])
  })

  it('keeps the repository as it was and explains why when the change is refused', async () => {
    const api = dashboardApi({
      'PATCH /api/v1/repos/201': () => jsonAnswer(403, { status: 403, code: 'forbidden' }),
    })
    const { wrapper } = await openRepos(api)

    await switchFor(wrapper, 'octo-org/api').trigger('click')
    await flushPromises()

    expect(switchFor(wrapper, 'octo-org/api').attributes('aria-checked')).toBe('false')
    expect(wrapper.text()).toContain(
      'octo-org/api was not changed. You do not have permission to do this.',
    )
  })
})
