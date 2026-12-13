import { mount } from '@vue/test-utils'
import { afterEach, describe, expect, it } from 'vitest'
import { nextTick } from 'vue'

import AppDialog from '@/components/AppDialog.vue'

function mountDialog(open: boolean) {
  return mount(AppDialog, {
    props: { open, title: 'Turn on reviews?' },
    slots: {
      default: '<p>The code is sent to the AI provider.</p>',
      actions: '<button type="button">Cancel</button>',
    },
    attachTo: document.body,
  })
}

describe('AppDialog', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('is named by its title and described by its text', () => {
    const wrapper = mountDialog(true)
    const dialog = wrapper.get('dialog')

    expect(wrapper.get(`#${dialog.attributes('aria-labelledby')}`).text()).toBe('Turn on reviews?')
    expect(wrapper.get(`#${dialog.attributes('aria-describedby')}`).text()).toBe(
      'The code is sent to the AI provider.',
    )
    expect(dialog.element.open).toBe(true)
  })

  it('opens and closes with its prop, and gives the focus back to the element that opened it', async () => {
    const opener = document.createElement('button')
    document.body.append(opener)
    opener.focus()
    const wrapper = mountDialog(false)
    const dialog = wrapper.get('dialog').element as HTMLDialogElement

    expect(dialog.open).toBe(false)
    await wrapper.setProps({ open: true })
    expect(dialog.open).toBe(true)
    // A browser moves the focus into the dialog; jsdom's stand-in does not.
    wrapper.get<HTMLButtonElement>('dialog button').element.focus()

    await wrapper.setProps({ open: false })
    expect(dialog.open).toBe(false)
    expect(document.activeElement).toBe(opener)
    expect(wrapper.emitted('close')).toHaveLength(1)
  })

  it('tells the parent when the browser closes it, as with the Escape key', async () => {
    const wrapper = mountDialog(true)
    const dialog = wrapper.get('dialog').element as HTMLDialogElement

    dialog.close()
    await nextTick()

    expect(wrapper.emitted('close')).toHaveLength(1)
  })
})
