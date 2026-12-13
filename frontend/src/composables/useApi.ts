import { useRouter } from 'vue-router'

import { createApiClient } from '@/api/client'
import { config } from '@/config'
import { useAuthStore } from '@/stores/auth'

/**
 * The API client for pages: it sends the session token, and when the API refuses it, it forgets the
 * session and signs in again, coming back to the current page.
 */
export function useApi() {
  const auth = useAuthStore()
  const router = useRouter()
  return createApiClient({
    baseUrl: config.apiBaseUrl,
    token: () => auth.token(),
    onUnauthorized: () => {
      auth.expire()
      auth.startSignIn(router.currentRoute.value.path)
    },
  })
}
