/**
 * jsdom 31 knows the <dialog> element but not its showModal() and close() methods. These stand-ins
 * only open and close it; the real focus trap and the Escape key are tested in a browser (e2e).
 */
if (typeof HTMLDialogElement.prototype.showModal !== 'function') {
  HTMLDialogElement.prototype.showModal = function showModal(this: HTMLDialogElement) {
    this.open = true
  }
  HTMLDialogElement.prototype.close = function close(this: HTMLDialogElement) {
    if (this.open) {
      this.open = false
      this.dispatchEvent(new Event('close'))
    }
  }
}

/**
 * From 31.2, jsdom answers media queries itself, for a screen 1024 pixels wide. The tests keep the
 * answer they had before: no query matches, as on a narrow screen in light mode. A test that needs
 * another answer stubs matchMedia itself, and vi.unstubAllGlobals() brings this one back.
 */
window.matchMedia = (media: string): MediaQueryList =>
  Object.assign(new EventTarget(), {
    matches: false,
    media,
    onchange: null,
    addListener: () => undefined,
    removeListener: () => undefined,
  })
