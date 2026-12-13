import { describe, expect, it } from 'vitest'

import type { Expected } from '@/api/types'
import {
  bodyOf,
  errorText,
  type FieldValue,
  fieldKind,
  fieldsOf,
  fromField,
  settingErrorsOf,
  toField,
} from '@/pages/settingsForm'

import { settingsView } from '../../__tests__/fakeApi'

const choice: Expected = { kind: 'one_of', values: ['en', 'fr'] }
const yesNo: Expected = { kind: 'true_or_false' }
const number: Expected = { kind: 'whole_number', min: 0, max: 50 }
const list: Expected = { kind: 'list_of', values: ['bug', 'tests'] }
const patterns: Expected = { kind: 'patterns', maxLength: 200, maxItems: 50 }
const text: Expected = { kind: 'text', maxLength: 1000 }

describe('settings form', () => {
  it('picks a control for each kind of setting, and a text field for a kind it does not know', () => {
    expect([choice, yesNo, number, list, patterns, text].map(fieldKind)).toEqual([
      'choice',
      'yesNo',
      'number',
      'checkboxes',
      'patterns',
      'text',
    ])
    expect(fieldKind({ kind: 'colour' })).toBe('text')
  })

  it('fills a field from what the dashboard saved, and leaves it empty otherwise', () => {
    expect(toField(choice, 'fr')).toBe('fr')
    expect(toField(yesNo, false)).toBe('false')
    expect(toField(number, 4)).toBe('4')
    expect(toField(list, ['bug'])).toEqual(['bug'])
    expect(toField(patterns, ['docs/**', '*.md'])).toBe('docs/**\n*.md')
    expect(toField(text, 'Be brief.')).toBe('Be brief.')
    expect(toField(choice, undefined)).toBe('')
    expect(toField(list, undefined)).toEqual([])
  })

  it('saves what a field holds in the shape of the file, and nothing for an empty field', () => {
    expect(fromField(choice, 'fr')).toBe('fr')
    expect(fromField(yesNo, 'false')).toBe(false)
    expect(fromField(yesNo, 'true')).toBe(true)
    expect(fromField(number, ' 4 ')).toBe(4)
    expect(fromField(list, ['bug'])).toEqual(['bug'])
    expect(fromField(patterns, ' docs/** \n\n*.md\n')).toEqual(['docs/**', '*.md'])
    expect(fromField(text, '  Be brief.\n')).toBe('  Be brief.\n')
    const empties: [Expected, FieldValue][] = [
      [choice, ''],
      [number, '  '],
      [list, []],
      [patterns, '\n\n'],
      [text, ' '],
    ]
    for (const [expected, empty] of empties) {
      expect(fromField(expected, empty)).toBeUndefined()
    }
  })

  it('sends a number that is not whole as typed, so the API can say what it accepts', () => {
    expect(fromField(number, '3.5')).toBe('3.5')
    expect(fromField(number, 'ten')).toBe('ten')
  })

  it('fills the fields of the settings the dashboard can set, and builds the body back', () => {
    const view = settingsView({ dashboard: { language: 'fr', exclude: ['docs/**'] } })

    const fields = fieldsOf(view)

    expect(Object.keys(fields)).not.toContain('enabled')
    expect(fields).toMatchObject({
      language: 'fr',
      exclude: 'docs/**',
      max_comments: '',
      focus: [],
    })
    expect(bodyOf(view, { ...fields, max_comments: '7', enabled: 'false' })).toEqual({
      language: 'fr',
      exclude: ['docs/**'],
      max_comments: 7,
    })
  })

  it('keeps only the well-formed errors of the problem', () => {
    expect(
      settingErrorsOf([
        { setting: 'language', problem: 'INVALID_VALUE', expected: choice },
        { setting: 'colour' },
        'oops',
        null,
      ]),
    ).toEqual([{ setting: 'language', problem: 'INVALID_VALUE', expected: choice }])
    expect(settingErrorsOf(undefined)).toEqual([])
  })

  it('says what each wrong setting accepts', () => {
    const invalid = (expected: Expected) => errorText({ problem: 'INVALID_VALUE', expected }, null)

    expect(invalid(choice)).toEqual({
      key: 'pages.repository.settings.errors.oneOf',
      values: { values: 'en, fr' },
    })
    expect(invalid(list).key).toBe('pages.repository.settings.errors.listOf')
    expect(invalid(number)).toEqual({
      key: 'pages.repository.settings.errors.wholeNumber',
      values: { min: 0, max: 50 },
    })
    expect(invalid(yesNo).key).toBe('pages.repository.settings.errors.yesNo')
    expect(invalid(patterns).key).toBe('pages.repository.settings.errors.patterns')
    expect(invalid(text).key).toBe('pages.repository.settings.errors.invalid')
    expect(errorText({ problem: 'INVALID_VALUE' }, number).key).toBe(
      'pages.repository.settings.errors.wholeNumber',
    )
    expect(errorText({ problem: 'UNKNOWN_SETTING' }, null).key).toBe(
      'pages.repository.settings.errors.unknown',
    )
  })

  it('gives the bounds of the dashboard for a value that is too long', () => {
    expect(errorText({ problem: 'TOO_LONG' }, text)).toEqual({
      key: 'pages.repository.settings.errors.tooLong',
      values: { max: 1000 },
    })
    expect(errorText({ problem: 'TOO_LONG' }, patterns)).toEqual({
      key: 'pages.repository.settings.errors.tooManyPatterns',
      values: { maxItems: 50, maxLength: 200 },
    })
  })
})
