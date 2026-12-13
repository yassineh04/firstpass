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
