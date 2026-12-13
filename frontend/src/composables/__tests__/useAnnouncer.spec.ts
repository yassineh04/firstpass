import { describe, expect, it } from 'vitest'
import { nextTick } from 'vue'

import { useAnnouncer } from '@/composables/useAnnouncer'

describe('useAnnouncer', () => {
  it('empties the region before each message, so the same words are read again', async () => {
    const { message, announce } = useAnnouncer()

    await announce('Page not found')
    expect(message.value).toBe('Page not found')

    const again = announce('Page not found')
    expect(message.value).toBe('')
    await again
    await nextTick()
    expect(message.value).toBe('Page not found')
  })
})
