import type { Expected, RepositorySettings, SettingError } from '@/api/types'

/**
 * The settings form of a repository speaks the language of `.firstpass.yml` (ADR 0017): each field
 * holds what the dashboard saved under one key, and an empty field saves nothing for that key, so
 * the file or the default applies. The API checks every value; the form only shapes them.
 */

/** The control that edits a setting, from what the setting accepts. */
export type FieldKind = 'choice' | 'yesNo' | 'number' | 'checkboxes' | 'patterns' | 'text'

/** What a field holds: text for most controls, the checked values for checkboxes. */
export type FieldValue = string | string[]

export function fieldKind(expected: Expected): FieldKind {
  switch (expected.kind) {
    case 'one_of':
      return 'choice'
    case 'true_or_false':
      return 'yesNo'
    case 'whole_number':
      return 'number'
    case 'list_of':
      return 'checkboxes'
    case 'patterns':
      return 'patterns'
    default:
      return 'text'
  }
}

/** The field for a saved value; undefined (nothing saved) gives an empty field. */
export function toField(expected: Expected, saved: unknown): FieldValue {
  const kind = fieldKind(expected)
  if (kind === 'checkboxes') {
    return Array.isArray(saved) ? saved.map(String) : []
  }
  if (saved === undefined || saved === null) {
    return ''
  }
  if (kind === 'patterns' && Array.isArray(saved)) {
    return saved.map(String).join('\n')
  }
  return String(saved)
}

/** The value to save for a field, or undefined when the field is empty. */
export function fromField(expected: Expected, field: FieldValue): unknown {
  if (Array.isArray(field)) {
    return field.length > 0 ? field : undefined
  }
  const text = field.trim()
  if (text === '') {
    return undefined
  }
  switch (fieldKind(expected)) {
    case 'yesNo':
      return text === 'true'
    case 'number':
      // Anything else goes as typed, so the API explains what it accepts.
      return /^-?\d+$/.test(text) ? Number(text) : text
    case 'patterns':
      return text
        .split('\n')
        .map((line) => line.trim())
        .filter((line) => line !== '')
    case 'text':
      return field
    default:
      return text
  }
}

/** The fields of every setting the dashboard can set, filled with what it saved. */
export function fieldsOf(view: RepositorySettings): Record<string, FieldValue> {
  return Object.fromEntries(
    view.settings
      .filter((setting) => setting.expected)
      .map((setting) => [
        setting.key,
        toField(setting.expected as Expected, view.dashboard[setting.key]),
      ]),
  )
}

/** The body of the save: one key for each field that is not empty. */
export function bodyOf(
  view: RepositorySettings,
  fields: Record<string, FieldValue>,
): Record<string, unknown> {
  const body: Record<string, unknown> = {}
  for (const setting of view.settings) {
    const field = fields[setting.key]
    if (setting.expected && field !== undefined) {
      const value = fromField(setting.expected, field)
      if (value !== undefined) {
        body[setting.key] = value
      }
    }
  }
  return body
}

/** The `errors` of an `invalid_settings` problem, keeping only well-formed entries. */
export function settingErrorsOf(errors: unknown): SettingError[] {
  if (!Array.isArray(errors)) {
    return []
  }
  return errors.filter(
    (error): error is SettingError =>
      typeof error === 'object' &&
      error !== null &&
      typeof (error as { problem?: unknown }).problem === 'string',
  )
}

/** A translation key and its values: what to write for a wrong setting. */
export interface ErrorText {
  key: string
  values: Record<string, string | number>
}

/**
 * Says what a wrong setting accepts. The API sends what the setting accepts with an invalid value;
 * the bounds of a value that is too long come from the setting itself.
 */
export function errorText(error: SettingError, rule: Expected | null | undefined): ErrorText {
  const prefix = 'pages.repository.settings.errors'
  if (error.problem === 'UNKNOWN_SETTING') {
    return { key: `${prefix}.unknown`, values: {} }
  }
  if (error.problem === 'TOO_LONG') {
    return rule?.maxItems
      ? {
          key: `${prefix}.tooManyPatterns`,
          values: { maxItems: rule.maxItems, maxLength: rule.maxLength ?? 0 },
        }
      : { key: `${prefix}.tooLong`, values: { max: rule?.maxLength ?? 0 } }
  }
  const expected = error.expected ?? rule
  switch (expected?.kind) {
    case 'one_of':
      return { key: `${prefix}.oneOf`, values: { values: (expected.values ?? []).join(', ') } }
    case 'list_of':
      return { key: `${prefix}.listOf`, values: { values: (expected.values ?? []).join(', ') } }
    case 'whole_number':
      return {
        key: `${prefix}.wholeNumber`,
        values: { min: expected.min ?? 0, max: expected.max ?? 0 },
      }
    case 'true_or_false':
      return { key: `${prefix}.yesNo`, values: {} }
    case 'patterns':
      return { key: `${prefix}.patterns`, values: {} }
    default:
      return { key: `${prefix}.invalid`, values: {} }
  }
}
