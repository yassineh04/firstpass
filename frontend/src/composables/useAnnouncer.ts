import { computed, nextTick, shallowRef } from 'vue'

const message = shallowRef('')

/**
 * One polite live region for the whole app, in App.vue: what is put there is read by screen
 * readers without moving the focus (WCAG 4.1.3).
 */
export function useAnnouncer() {
  async function announce(text: string) {
    // Emptied first, so the same words twice in a row are read again.
    message.value = ''
    await nextTick()
    message.value = text
  }

  return { message: computed(() => message.value), announce }
}
