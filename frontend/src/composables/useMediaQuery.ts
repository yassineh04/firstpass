import { getCurrentScope, onScopeDispose, readonly, shallowRef, type Ref } from 'vue'

/**
 * Whether a CSS media query matches now, kept up to date while the calling component lives. Where
 * the browser cannot tell (no matchMedia), the answer is false.
 */
export function useMediaQuery(query: string): Readonly<Ref<boolean>> {
  const matches = shallowRef(false)
  if (typeof window.matchMedia !== 'function') {
    return readonly(matches)
  }
  const list = window.matchMedia(query)
  matches.value = list.matches
  const update = (event: { matches: boolean }) => {
    matches.value = event.matches
  }
  list.addEventListener('change', update)
  if (getCurrentScope()) {
    onScopeDispose(() => list.removeEventListener('change', update))
  }
  return readonly(matches)
}
