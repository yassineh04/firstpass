import { describe, expect, it } from 'vitest'

import { readConfig } from '@/config'

describe('readConfig', () => {
  it('uses the local API and no install link by default', () => {
    expect(readConfig({})).toEqual({ apiBaseUrl: 'http://127.0.0.1:8081', installUrl: null })
  })

  it('reads the API address without its trailing slash', () => {
    expect(readConfig({ VITE_API_BASE_URL: 'https://api.example.com/ ' }).apiBaseUrl).toBe(
      'https://api.example.com',
    )
  })

  it('refuses an API address that is not http or https', () => {
    expect(() => readConfig({ VITE_API_BASE_URL: 'javascript:alert(1)' })).toThrow(
      'VITE_API_BASE_URL must be an http or https URL',
    )
    expect(() => readConfig({ VITE_API_BASE_URL: 'not a url' })).toThrow()
  })

  it('builds the install link that GitHub documents from the app name', () => {
    expect(readConfig({ VITE_GITHUB_APP_SLUG: 'firstpass-dev' }).installUrl).toBe(
      'https://github.com/apps/firstpass-dev/installations/new',
    )
  })

  it('shows no install link for a name that could leave the GitHub page', () => {
    expect(readConfig({ VITE_GITHUB_APP_SLUG: '../evil' }).installUrl).toBeNull()
    expect(readConfig({ VITE_GITHUB_APP_SLUG: 'a/b' }).installUrl).toBeNull()
  })
})
