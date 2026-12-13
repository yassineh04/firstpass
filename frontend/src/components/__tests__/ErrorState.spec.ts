import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'

import ErrorState from '@/components/ErrorState.vue'

describe('ErrorState', () => {
  it('announces the message at once and offers to try again', async () => {
    const wrapper = mount(ErrorState, {
      props: { message: 'GitHub could not be reached.', retryLabel: 'Try again' },
    })

    expect(wrapper.find('[role="alert"]').text()).toContain('GitHub could not be reached.')
    await wrapper.find('button').trigger('click')
    expect(wrapper.emitted('retry')).toHaveLength(1)
  })
})
