import { defineStore } from 'pinia'
import { shallowRef } from 'vue'

import type { ApiClient } from '@/api/client'
import type { Installation, Repository, Usage } from '@/api/types'

/**
 * The installations the signed-in user can see, their repositories and today's usage.
 * Pages pass their API client, so a refused session signs in again from the right page.
 */
export const useReposStore = defineStore('repos', () => {
  const installations = shallowRef<Installation[]>([])
  const repositories = shallowRef<ReadonlyMap<number, Repository[]>>(new Map())
  const usage = shallowRef<Usage[]>([])

  /** Loads everything again; on failure, what was loaded before stays. */
  async function load(api: ApiClient) {
    const [found, today] = await Promise.all([
      api.call('get', '/api/v1/installations'),
      api.call('get', '/api/v1/usage'),
    ])
    // One call per installation: most people have one or two (a known limit of this page).
    const lists = await Promise.all(
      found.map((each) =>
        api.call('get', '/api/v1/installations/{installationId}/repos', {
          path: { installationId: each.id },
        }),
      ),
    )
    installations.value = found
    repositories.value = new Map(found.map((each, index) => [each.id, lists[index] ?? []]))
    usage.value = today
  }

  function repositoriesOf(installationId: number): Repository[] {
    return repositories.value.get(installationId) ?? []
  }

  function usageOf(installationId: number): Usage | null {
    return usage.value.find((each) => each.installationId === installationId) ?? null
  }

  /**
   * Turns reviews on or off for a repository (admins only). Turning on a private repository needs
   * `consent`, which the API records with the login and the time.
   */
  async function setEnabled(api: ApiClient, repoId: number, enabled: boolean, consent: boolean) {
    const updated = await api.call('patch', '/api/v1/repos/{repoId}', {
      path: { repoId },
      body: { enabled, consent },
    })
    repositories.value = new Map(
      [...repositories.value].map(([installationId, list]) => [
        installationId,
        list.map((each) => (each.id === updated.id ? updated : each)),
      ]),
    )
    return updated
  }

  return { installations, repositoriesOf, usageOf, load, setEnabled }
})
