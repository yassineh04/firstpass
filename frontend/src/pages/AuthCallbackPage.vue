<script setup lang="ts">
import { onMounted, shallowRef } from 'vue'
import { useI18n } from 'vue-i18n'
import { type LocationQueryValue, useRoute, useRouter } from 'vue-router'

import { errorMessageKey } from '@/api/errors'
import { ApiError, UNKNOWN_ERROR } from '@/api/problem'
import AppSkeleton from '@/components/AppSkeleton.vue'
import ErrorState from '@/components/ErrorState.vue'
import { safeReturnTo } from '@/router/returnTo'
import { useAuthStore } from '@/stores/auth'

const { t } = useI18n()
const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

/** The code of the error to explain, or null while the sign-in goes on. */
const failure = shallowRef<string | null>(null)

function first(value: LocationQueryValue | LocationQueryValue[] | undefined): string | null {
  const single = Array.isArray(value) ? value[0] : value
  return single ?? null
}

const code = first(route.query.code)
const error = first(route.query.error)
const returnTo = safeReturnTo(first(route.query.returnTo))

onMounted(async () => {
  // The one-time code leaves the address bar and the history at once.
  await router.replace({ name: 'auth' })
  if (error || !code) {
    failure.value = error ?? 'missing_code'
    return
  }
  try {
    await auth.completeSignIn(code)
    await router.replace(returnTo)
  } catch (cause) {
    failure.value = cause instanceof ApiError ? cause.code : UNKNOWN_ERROR
  }
})
</script>

<template>
  <h1 tabindex="-1" class="text-3xl font-bold tracking-tight">{{ t('pages.auth.title') }}</h1>
  <ErrorState
    v-if="failure"
    class="mt-6 max-w-prose"
    :message="t(errorMessageKey(failure))"
    :retry-label="t('auth.signInAgain')"
    @retry="auth.startSignIn(returnTo)"
  />
  <AppSkeleton v-else class="mt-6 max-w-prose" :label="t('pages.auth.progress')" :lines="2" />
</template>
