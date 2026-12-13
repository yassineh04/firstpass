import { nextTick, onUnmounted, type Ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { type RouteLocationNormalized, START_LOCATION, useRouter } from 'vue-router'

import { useAnnouncer } from './useAnnouncer'

/** A move between the tabs of one page: the same parent route, another child. */
function isTabChange(to: RouteLocationNormalized, from: RouteLocationNormalized): boolean {
  return to.matched.length > 1 && to.matched[0] === from.matched[0]
}

/**
 * After a navigation inside the app, moves the focus to the new page heading and announces the
 * page title (WCAG 2.4.3). The first page load is left to the browser, and a change of tab to the
 * tabs, which keep the focus on the selected tab.
 */
export function useFocusOnRouteChange(main: Readonly<Ref<HTMLElement | null>>) {
  const router = useRouter()
  const { t } = useI18n()
  const { announce } = useAnnouncer()

  const remove = router.afterEach(async (to, from, failure) => {
    if (failure || from === START_LOCATION || isTabChange(to, from)) {
      return
    }
    await nextTick()
    main.value?.querySelector<HTMLElement>('h1')?.focus()
    if (to.meta.titleKey) {
      await announce(t(to.meta.titleKey))
    }
  })
  onUnmounted(remove)
}
