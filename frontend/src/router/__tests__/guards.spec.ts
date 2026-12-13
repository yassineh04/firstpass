import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { RouteLocationNormalized } from 'vue-router'

import { signIn } from '@/__tests__/signIn'
import { leaveTo } from '@/browser'
import { requireSignIn } from '@/router/guards'
import { safeReturnTo } from '@/router/returnTo'

vi.mock('@/browser', () => ({ leaveTo: vi.fn() }))

function to(path: string, requiresAuth: boolean) {
  return { path, meta: { requiresAuth } } as unknown as RouteLocationNormalized
}

describe('requireSignIn', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
  })

  afterEach(() => {
    vi.mocked(leaveTo).mockReset()
  })

  it('lets anyone open a public page', () => {
    expect(requireSignIn(to('/how-it-works', false))).toBe(true)
    expect(leaveTo).not.toHaveBeenCalled()
  })

  it('stops a signed-out visitor and starts the sign-in with the page to come back to', () => {
    expect(requireSignIn(to('/reviews/abc-123', true))).toBe(false)
    expect(leaveTo).toHaveBeenCalledWith(
      'http://127.0.0.1:8081/api/v1/auth/login?returnTo=%2Freviews%2Fabc-123',
    )
  })

  it('lets a signed-in user through', async () => {
    await signIn()

    expect(requireSignIn(to('/repos', true))).toBe(true)
    expect(leaveTo).not.toHaveBeenCalled()
  })
})

describe('safeReturnTo', () => {
  it.each(['/repos', '/repos/42', '/reviews/a1b2-c3_d4', '/'])('keeps the route %s', (route) => {
    expect(safeReturnTo(route)).toBe(route)
  })

  it.each([
    null,
    '',
    'repos',
    '//evil.example',
    'https://evil.example',
    '/repos?tab=settings',
    '/repos#x',
    `/${'a'.repeat(100)}`,
  ])('replaces %s with /repos', (value) => {
    expect(safeReturnTo(value)).toBe('/repos')
  })

  it('accepts a route of 100 characters', () => {
    const route = `/${'a'.repeat(99)}`

    expect(safeReturnTo(route)).toBe(route)
  })
})
