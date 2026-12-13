<script setup lang="ts">
import { onMounted, useId, useTemplateRef, watch } from 'vue'

/**
 * A modal dialog on the native <dialog> element: showModal() makes the rest of the page inert, so
 * the focus stays inside, and Escape closes it. The focus goes back to where it was when it closes.
 * Put `autofocus` on the element that should get the focus first.
 */
const props = defineProps<{
  open: boolean
  title: string
}>()

const emit = defineEmits<{ close: [] }>()
const dialog = useTemplateRef<HTMLDialogElement>('dialog')
const titleId = useId()
const bodyId = useId()
let opener: HTMLElement | null = null

function sync(open: boolean) {
  const element = dialog.value
  if (!element) {
    return
  }
  if (open && !element.open) {
    opener = document.activeElement instanceof HTMLElement ? document.activeElement : null
    element.showModal()
  } else if (!open && element.open) {
    element.close()
  }
}

watch(() => props.open, sync, { flush: 'post' })
onMounted(() => sync(props.open))

// Closed by Escape or by close(): the focus goes back and the parent hears of it.
function onClose() {
  opener?.focus()
  opener = null
  emit('close')
}
</script>

<template>
  <dialog
    ref="dialog"
    :aria-labelledby="titleId"
    :aria-describedby="bodyId"
    class="m-auto w-[calc(100%-2rem)] max-w-lg rounded-lg border border-slate-300 bg-white p-6 text-slate-900 shadow-xl backdrop:bg-slate-950/60 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-100"
    @close="onClose"
  >
    <h2 :id="titleId" class="text-xl font-semibold">{{ title }}</h2>
    <div :id="bodyId" class="mt-4 space-y-3 text-slate-800 dark:text-slate-200">
      <slot />
    </div>
    <div class="mt-6 flex flex-wrap justify-end gap-3">
      <slot name="actions" />
    </div>
  </dialog>
</template>
