import { flushPromises } from '@vue/test-utils'
import { afterEach, describe, expect, it, vi } from 'vitest'

import type { RepositorySettings } from '@/api/types'

import { fakeFetch, type FakeRoute, repository, settingsView } from '../../__tests__/fakeApi'
import { mountApp } from '../../__tests__/mountApp'
import { jsonAnswer, signIn } from '../../__tests__/signIn'

function settingsApi(view: RepositorySettings, extra: Record<string, FakeRoute> = {}) {
  return fakeFetch({ 'GET /api/v1/repos/201/settings': () => jsonAnswer(200, view), ...extra })
}

async function open(api: ReturnType<typeof fakeFetch>) {
  const mounted = await mountApp('/repos/201/settings', 'en', async () => {
    await signIn()
    vi.stubGlobal('fetch', api.fetch)
  })
  await flushPromises()
  return mounted
}

function fieldFor(wrapper: Awaited<ReturnType<typeof mountApp>>['wrapper'], label: string) {
  const found = wrapper.findAll('label').find((each) => each.text() === label)
  return wrapper.get(`#${found?.attributes('for')}`)
}

describe('RepositorySettingsTab', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    document.body.innerHTML = ''
  })

  it('shows every setting in use with where it comes from, and what the file said', async () => {
    const view = settingsView({
      settings: settingsView().settings.map((setting) =>
        setting.key === 'language' ? { ...setting, value: 'fr', source: 'FILE' } : setting,
      ),
      file: {
        ref: 'main',
        readAt: '2026-12-11T08:00:00Z',
        found: true,
        settings: { language: 'fr' },
        issues: [{ setting: 'colour', problem: 'UNKNOWN_SETTING' }],
      },
    })
    const { wrapper } = await open(settingsApi(view))

    const rows = wrapper
      .findAll('li')
      .filter((card) => card.find('dl').exists())
      .map((card) => card.findAll('dd').map((dd) => dd.text().replace(/\s+/g, ' ')))
    expect(rows).toContainEqual(['Reviews on enabled', 'Yes', 'Default'])
    expect(rows).toContainEqual(['Review language language', 'fr', '.firstpass.yml file'])
    expect(rows).toContainEqual(['Files to leave out exclude', 'None', 'Default'])
    expect(rows).toContainEqual(['Focus focus', 'bug, security', 'Default'])
    expect(wrapper.text()).toContain('Read on main at the last review')
    expect(wrapper.text()).toContain('colour Unknown setting: ignored.')
    const described = (fieldFor(wrapper, 'Review language').attributes('aria-describedby') ?? '')
      .split(' ')
      .map((id) => wrapper.get(`#${id}`).text())
    expect(described).toContain(
      'The .firstpass.yml file sets this setting, so this field is not used.',
    )
  })

  it('fills the form with what the dashboard saved, and leaves out the switch setting', async () => {
    const view = settingsView({
      dashboard: { language: 'fr', max_comments: 4, focus: ['tests'], exclude: ['docs/**'] },
      updatedBy: 'hubot',
      updatedAt: '2026-12-10T09:00:00Z',
    })
    const { wrapper } = await open(settingsApi(view))

    expect((fieldFor(wrapper, 'Review language').element as HTMLSelectElement).value).toBe('fr')
    expect((fieldFor(wrapper, 'Most comments on lines').element as HTMLInputElement).value).toBe(
      '4',
    )
    expect((fieldFor(wrapper, 'Files to leave out').element as HTMLTextAreaElement).value).toBe(
      'docs/**',
    )
    expect(
      wrapper
        .findAll('input[type="checkbox"]')
        .map((box) => [box.attributes('value'), (box.element as HTMLInputElement).checked]),
    ).toEqual([
      ['bug', false],
      ['security', false],
      ['tests', true],
    ])
    expect(wrapper.findAll('label').map((label) => label.text())).not.toContain('Reviews on')
    expect(wrapper.text()).toContain('Last saved by hubot on')
    const hint = wrapper.get(
      `#${fieldFor(wrapper, 'Most comments on lines').attributes('aria-describedby')}`,
    )
    expect(hint.text()).toContain('From 0 to 50.')
  })

  it('saves the fields that are filled, then shows the answer', async () => {
    const saved = settingsView({
      dashboard: { language: 'fr', max_comments: 7 },
      updatedBy: 'octocat',
      updatedAt: '2026-12-12T11:00:00Z',
    })
    const api = settingsApi(settingsView(), {
      'PUT /api/v1/repos/201/settings': () => jsonAnswer(200, saved),
    })
    const { wrapper } = await open(api)

    await fieldFor(wrapper, 'Review language').setValue('fr')
    await fieldFor(wrapper, 'Most comments on lines').setValue('7')
    await fieldFor(wrapper, 'Suggested fixes').setValue('false')
    await fieldFor(wrapper, 'Review instructions').setValue('Be brief.')
    await wrapper.get('form').trigger('submit')
    await flushPromises()

    expect(api.requests.find((request) => request.method === 'PUT')?.body).toEqual({
      language: 'fr',
      max_comments: 7,
      suggestions: false,
      instructions: 'Be brief.',
    })
    expect(wrapper.text()).toContain('Settings saved.')
    expect(wrapper.text()).toContain('Last saved by octocat on')
  })

  it('lists every wrong setting at the top, focused, and ties each message to its field', async () => {
    const api = settingsApi(settingsView(), {
      'PUT /api/v1/repos/201/settings': () =>
        jsonAnswer(400, {
          status: 400,
          code: 'invalid_settings',
          errors: [
            {
              setting: 'max_comments',
              problem: 'INVALID_VALUE',
              expected: { kind: 'whole_number', min: 0, max: 50 },
            },
            { setting: 'instructions', problem: 'TOO_LONG', expected: null },
          ],
        }),
    })
    const { wrapper } = await open(api)

    await fieldFor(wrapper, 'Most comments on lines').setValue('99')
    await wrapper.get('form').trigger('submit')
    await flushPromises()

    const summary = wrapper.get('[role="group"]')
    expect(document.activeElement).toBe(summary.element)
    expect(summary.text()).toContain('Nothing was saved. Fix these settings:')
    expect(summary.text()).toContain('Most comments on lines: Enter a whole number from 0 to 50.')
    expect(summary.text()).toContain('Review instructions: Enter at most 1000 characters.')

    const field = fieldFor(wrapper, 'Most comments on lines')
    expect(field.attributes('aria-invalid')).toBe('true')
    const described = (field.attributes('aria-describedby') ?? '')
      .split(' ')
      .map((id) => wrapper.get(`#${id}`).text())
    expect(described).toContain('Enter a whole number from 0 to 50.')

    await summary.findAll('a')[0]?.trigger('click')
    expect(document.activeElement).toBe(field.element)
  })

  it('clears the wrong settings once a save goes through', async () => {
    let saves = 0
    const api = settingsApi(settingsView(), {
      'PUT /api/v1/repos/201/settings': () =>
        ++saves === 1
          ? jsonAnswer(400, {
              status: 400,
              code: 'invalid_settings',
              errors: [{ setting: 'max_comments', problem: 'INVALID_VALUE' }],
            })
          : jsonAnswer(200, settingsView()),
    })
    const { wrapper } = await open(api)

    await wrapper.get('form').trigger('submit')
    await flushPromises()
    expect(wrapper.find('[role="group"]').exists()).toBe(true)

    await wrapper.get('form').trigger('submit')
    await flushPromises()
    expect(wrapper.find('[role="group"]').exists()).toBe(false)
    expect(fieldFor(wrapper, 'Most comments on lines').attributes('aria-invalid')).toBeUndefined()
    expect(wrapper.text()).toContain('Settings saved.')
  })

  it('explains other failures of a save without listing settings', async () => {
    const api = settingsApi(settingsView(), {
      'PUT /api/v1/repos/201/settings': () => jsonAnswer(403, { status: 403, code: 'forbidden' }),
    })
    const { wrapper } = await open(api)

    await wrapper.get('form').trigger('submit')
    await flushPromises()

    expect(wrapper.find('[role="group"]').exists()).toBe(false)
    expect(wrapper.text()).toContain('You do not have permission to do this.')
  })

  it('shows no form to someone who is not an admin', async () => {
    const view = settingsView({ repository: repository({ permission: 'WRITE' }) })
    const { wrapper } = await open(settingsApi(view))

    expect(wrapper.find('form').exists()).toBe(false)
    expect(wrapper.text()).toContain('Only an admin of this repository can change its settings.')
    expect(wrapper.text()).toContain('No review yet, so the .firstpass.yml file has not been read.')
  })
})
