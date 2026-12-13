import { describe, expect, it } from 'vitest'

import { contentSecurityPolicy, readConfig } from '@/appConfig'

describe('readConfig', () => {
  it('uses the local API and no install link by default', () => {
    expect(readConfig({})).toEqual({
      apiBaseUrl: 'http://127.0.0.1:8081',
      installUrl: null,
      publicOnly: false,
    })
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

  it('keeps to the public pages only when asked in so many words', () => {
    expect(readConfig({ VITE_PUBLIC_ONLY: 'true' }).publicOnly).toBe(true)
    expect(readConfig({ VITE_PUBLIC_ONLY: ' true ' }).publicOnly).toBe(true)
    expect(readConfig({ VITE_PUBLIC_ONLY: 'false' }).publicOnly).toBe(false)
    expect(readConfig({ VITE_PUBLIC_ONLY: '1' }).publicOnly).toBe(false)
  })
})

describe('contentSecurityPolicy', () => {
  it('lets the page load its own files and call the API, and nothing else', () => {
    const policy = contentSecurityPolicy(
      readConfig({ VITE_API_BASE_URL: 'https://api.example.com/v1' }),
    )

    expect(policy.split('; ')).toEqual([
      "default-src 'none'",
      "script-src 'self'",
      "style-src 'self'",
      "img-src 'self'",
      'connect-src https://api.example.com',
      "base-uri 'none'",
      "form-action 'none'",
    ])
  })

  it('allows no call at all on the public pages, which have no API', () => {
    const policy = contentSecurityPolicy(readConfig({ VITE_PUBLIC_ONLY: 'true' }))

    expect(policy).toContain("connect-src 'none'")
    expect(policy).not.toContain('127.0.0.1')
  })
})
