import type { RouteLocationNormalized, RouteLocationRaw } from 'vue-router'

import { useAuthStore } from '@/stores/auth'

/** A page that needs a session sends a signed-out visitor to sign in, then back to that page. */
export function requireSignIn(to: RouteLocationNormalized): boolean {
  if (!to.meta.requiresAuth) {
    return true
  }
  const auth = useAuthStore()
  if (auth.isSignedIn()) {
    return true
  }
  auth.startSignIn(to.path)
  return false
}

/**
 * The public site has no API (ADR 0019): a page that needs one leads home instead, where the page
 * says how to run the dashboard.
 */
export function publicPagesOnly(to: RouteLocationNormalized): true | RouteLocationRaw {
  return to.meta.requiresAuth || to.meta.needsApi ? { name: 'home', replace: true } : true
}
