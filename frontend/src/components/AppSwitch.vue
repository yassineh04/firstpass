<script setup lang="ts">
import { useId } from 'vue'

/**
 * An on/off switch (ARIA switch pattern): a native button with role="switch" and aria-checked, so
 * Space and Enter toggle it. It only asks for the change; the parent decides and updates `checked`.
 * When unavailable it stays focusable (aria-disabled), so its explanation can still be read.
 */
const props = withDefaults(
  defineProps<{
    checked: boolean
    /** The accessible name, such as "Reviews for octo-org/api". */
    label: string
    /** The visible words for each state, so the state is never shown by colour alone. */
    onText: string
    offText: string
    /** Shown under the switch and read with it. */
    description?: string
    disabled?: boolean
    /** A change is being saved: clicks are ignored until it ends. */
    busy?: boolean
  }>(),
  { description: undefined, disabled: false, busy: false },
)

const emit = defineEmits<{ change: [next: boolean] }>()
const descriptionId = useId()

function toggle() {
  if (!props.disabled && !props.busy) {
    emit('change', !props.checked)
  }
}
</script>

<template>
  <div class="flex flex-col items-start gap-1">
    <button
      type="button"
      role="switch"
      :aria-checked="checked"
      :aria-label="label"
      :aria-disabled="disabled || busy || undefined"
      :aria-describedby="description ? descriptionId : undefined"
      class="inline-flex min-h-11 items-center gap-3 rounded-md px-1 aria-disabled:cursor-not-allowed"
      :class="{ 'cursor-wait': busy }"
      @click="toggle"
    >
      <span
        aria-hidden="true"
        class="relative inline-flex h-6 w-11 shrink-0 items-center rounded-full border-2 transition-colors"
        :class="[
          checked
            ? 'border-blue-700 bg-blue-700 dark:border-blue-300 dark:bg-blue-300'
            : 'border-slate-600 bg-white dark:border-slate-400 dark:bg-slate-900',
          disabled ? 'border-dashed' : '',
        ]"
      >
        <span
          class="h-4 w-4 rounded-full transition-transform"
          :class="
            checked
              ? 'translate-x-5 bg-white dark:bg-slate-950'
              : 'translate-x-0.5 bg-slate-600 dark:bg-slate-400'
          "
        ></span>
      </span>
      <span aria-hidden="true" class="text-sm font-medium">{{ checked ? onText : offText }}</span>
    </button>
    <p v-if="description" :id="descriptionId" class="text-sm text-slate-700 dark:text-slate-300">
      {{ description }}
    </p>
  </div>
</template>
