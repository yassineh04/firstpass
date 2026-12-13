import { createPinia, setActivePinia } from 'pinia'
import { beforeEach, describe, expect, it, vi } from 'vitest'

import { createApiClient } from '@/api/client'
import { ApiError } from '@/api/problem'
import { useReposStore } from '@/stores/repos'

import { fakeFetch, installation, repository, usage } from '../../__tests__/fakeApi'
import { jsonAnswer } from '../../__tests__/signIn'

function clientFor(fetch: typeof globalThis.fetch) {
  return createApiClient({
    baseUrl: 'http://api.test',
    token: () => 'session-token',
    onUnauthorized: vi.fn(),
    fetch,
  })
}

const personal = installation({ id: 102, account: 'octocat', accountType: 'User' })

describe('repos store', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
  })

  it('loads the installations, the repositories of each one and the usage of today', async () => {
    const api = fakeFetch({
      'GET /api/v1/installations': () => jsonAnswer(200, [installation(), personal]),
      'GET /api/v1/usage': () =>
        jsonAnswer(200, [usage(), usage({ installationId: 102, reviews: 20 })]),
      'GET /api/v1/installations/101/repos': () => jsonAnswer(200, [repository()]),
      'GET /api/v1/installations/102/repos': () =>
        jsonAnswer(200, [repository({ id: 202, fullName: 'octocat/notes' })]),
    })
    const repos = useReposStore()

    await repos.load(clientFor(api.fetch))

    expect(repos.installations.map((found) => found.account)).toEqual(['octo-org', 'octocat'])
    expect(repos.repositoriesOf(101).map((found) => found.fullName)).toEqual(['octo-org/api'])
    expect(repos.repositoriesOf(102).map((found) => found.fullName)).toEqual(['octocat/notes'])
    expect(repos.usageOf(102)?.reviews).toBe(20)
  })

  it('knows nothing of an installation it did not load', () => {
    const repos = useReposStore()

    expect(repos.repositoriesOf(999)).toEqual([])
    expect(repos.usageOf(999)).toBeNull()
  })

  it('keeps what it had when a new load fails', async () => {
    const working = fakeFetch({
      'GET /api/v1/installations': () => jsonAnswer(200, [installation()]),
      'GET /api/v1/usage': () => jsonAnswer(200, [usage()]),
      'GET /api/v1/installations/101/repos': () => jsonAnswer(200, [repository()]),
    })
    const failing = fakeFetch({
      'GET /api/v1/installations': () => jsonAnswer(200, [installation()]),
      'GET /api/v1/usage': () => jsonAnswer(200, [usage()]),
      'GET /api/v1/installations/101/repos': () =>
        jsonAnswer(500, { status: 500, code: 'internal_error' }),
    })
    const repos = useReposStore()
    await repos.load(clientFor(working.fetch))

    await expect(repos.load(clientFor(failing.fetch))).rejects.toMatchObject({
      code: 'internal_error',
    })

    expect(repos.repositoriesOf(101)).toHaveLength(1)
  })

  it('sends both fields of the change, then shows the repository as the API answers it', async () => {
    const api = fakeFetch({
      'GET /api/v1/installations': () => jsonAnswer(200, [installation()]),
      'GET /api/v1/usage': () => jsonAnswer(200, [usage()]),
      'GET /api/v1/installations/101/repos': () =>
        jsonAnswer(200, [repository(), repository({ id: 203, fullName: 'octo-org/web' })]),
      'PATCH /api/v1/repos/201': () =>
        jsonAnswer(
          200,
          repository({
            private: true,
            enabled: true,
            consent: { by: 'octocat', at: '2026-12-12T10:00:00Z' },
          }),
        ),
    })
    const repos = useReposStore()
    const client = clientFor(api.fetch)
    await repos.load(client)

    const updated = await repos.setEnabled(client, 201, true, true)

    expect(api.requests[api.requests.length - 1]).toEqual({
      method: 'PATCH',
      path: '/api/v1/repos/201',
      body: { enabled: true, consent: true },
    })
    expect(updated.enabled).toBe(true)
    expect(repos.repositoriesOf(101).map((found) => [found.id, found.enabled])).toEqual([
      [201, true],
      [203, false],
    ])
    expect(repos.repositoriesOf(101)[0]?.consent?.by).toBe('octocat')
  })

  it('leaves the repository as it was when the API refuses the change', async () => {
    const api = fakeFetch({
      'GET /api/v1/installations': () => jsonAnswer(200, [installation()]),
      'GET /api/v1/usage': () => jsonAnswer(200, [usage()]),
      'GET /api/v1/installations/101/repos': () => jsonAnswer(200, [repository()]),
      'PATCH /api/v1/repos/201': () => jsonAnswer(403, { status: 403, code: 'forbidden' }),
    })
    const repos = useReposStore()
    const client = clientFor(api.fetch)
    await repos.load(client)

    const failure = await repos.setEnabled(client, 201, true, false).catch((error) => error)

    expect(failure).toBeInstanceOf(ApiError)
    expect(failure).toMatchObject({ status: 403, code: 'forbidden' })
    expect(repos.repositoriesOf(101)[0]?.enabled).toBe(false)
  })

  it('finds a repository in the loaded lists, or one remembered from its own page', async () => {
    const api = fakeFetch({
      'GET /api/v1/installations': () => jsonAnswer(200, [installation()]),
      'GET /api/v1/usage': () => jsonAnswer(200, [usage()]),
      'GET /api/v1/installations/101/repos': () => jsonAnswer(200, [repository()]),
    })
    const repos = useReposStore()

    expect(repos.find(201)).toBeNull()
    repos.remember(repository({ id: 300, fullName: 'octo-org/other' }))
    expect(repos.find(300)?.fullName).toBe('octo-org/other')

    await repos.load(clientFor(api.fetch))
    repos.remember(repository({ enabled: true }))

    expect(repos.find(201)?.enabled).toBe(true)
    expect(repos.repositoriesOf(101)[0]?.enabled).toBe(true)
  })
})
