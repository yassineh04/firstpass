import type { RouteLocationNormalized } from 'vue-router'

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
