import type { Page } from '@playwright/test'

import { fakeDashboard, fakeSignIn } from './fakeApi'
import { expect, test } from './fixtures'

async function openRepositories(page: Page) {
  await page.goto('/#/repos')
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('My repositories')
}

const secretSwitch = (page: Page) =>
  page.getByRole('switch', { name: 'Reviews for octo-org/secret-sauce' })

test.describe('my repositories', () => {
  test.beforeEach(async ({ page, baseURL }) => {
    await fakeSignIn(page, baseURL ?? '')
  })

  test('an admin turns on a private repository with the keyboard, after accepting its use', async ({
    page,
    baseURL,
  }) => {
    const { changes } = await fakeDashboard(page, baseURL ?? '')
    await openRepositories(page)
    await expect(page.getByText('Reviews today: 3 of 20.')).toBeVisible()

    await secretSwitch(page).focus()
    await page.keyboard.press('Space')

    const dialog = page.getByRole('dialog', { name: 'Turn on reviews for octo-org/secret-sauce?' })
    await expect(dialog).toBeVisible()
    await expect(dialog.getByRole('button', { name: 'Cancel' })).toBeFocused()
    await page.keyboard.press('Tab')
    await expect(dialog.getByRole('button', { name: 'Accept and turn on' })).toBeFocused()
    await page.keyboard.press('Enter')

    await expect(dialog).toBeHidden()
    await expect(secretSwitch(page)).toHaveAttribute('aria-checked', 'true')
    await expect(secretSwitch(page)).toBeFocused()
    await expect(page.getByRole('status').filter({ hasText: 'Reviews are on' })).toContainText(
      'Reviews are on for octo-org/secret-sauce.',
    )
    expect(changes).toEqual([{ repoId: 202, body: { enabled: true, consent: true } }])
  })

  test('Escape closes the consent dialog, changes nothing and gives the focus back', async ({
    page,
    baseURL,
  }) => {
    const { changes } = await fakeDashboard(page, baseURL ?? '')
    await openRepositories(page)

    await secretSwitch(page).focus()
    await page.keyboard.press('Enter')
    const dialog = page.getByRole('dialog')
    await expect(dialog).toBeVisible()
    // The page behind is inert while the dialog is open: Tab never reaches it. After the last
    // button, Chromium lets the focus leave for its own toolbar, as native dialogs do.
    for (let presses = 0; presses < 4; presses += 1) {
      await page.keyboard.press('Tab')
      const behind = await dialog.evaluate((element) => {
        const focused = element.ownerDocument.activeElement
        return (
          focused !== null && focused !== element.ownerDocument.body && !element.contains(focused)
        )
      })
      expect(behind).toBe(false)
    }
    await page.keyboard.press('Escape')

    await expect(dialog).toBeHidden()
    await expect(secretSwitch(page)).toBeFocused()
    await expect(secretSwitch(page)).toHaveAttribute('aria-checked', 'false')
    expect(changes).toEqual([])
  })

  test('a public repository changes at once, and a reader cannot change one', async ({
    page,
    baseURL,
  }) => {
    const { changes } = await fakeDashboard(page, baseURL ?? '')
    await openRepositories(page)

    await page.getByRole('switch', { name: 'Reviews for octo-org/api' }).click()
    await expect(page.getByRole('switch', { name: 'Reviews for octo-org/api' })).toHaveAttribute(
      'aria-checked',
      'false',
    )

    const docs = page.getByRole('switch', { name: 'Reviews for octo-org/docs' })
    await expect(docs).toHaveAttribute('aria-disabled', 'true')
    await expect(docs).toHaveAccessibleDescription(
      'Only an admin of this repository can turn reviews on or off.',
    )
    await docs.focus()
    await page.keyboard.press('Space')
    await expect(docs).toHaveAttribute('aria-checked', 'false')
    expect(changes).toEqual([{ repoId: 201, body: { enabled: false, consent: false } }])
  })

  for (const { status, code, reason } of [
    { status: 403, code: 'forbidden', reason: 'You do not have permission to do this.' },
    {
      status: 400,
      code: 'consent_required',
      reason: 'A private repository can only be turned on once one of its admins accepts',
    },
  ]) {
    test(`a change refused with ${status} ${code} is explained and nothing changes`, async ({
      page,
      baseURL,
    }) => {
      await fakeDashboard(page, baseURL ?? '', { refuseChange: { status, code } })
      await openRepositories(page)

      await secretSwitch(page).click()
      await page.getByRole('button', { name: 'Accept and turn on' }).click()

      await expect(page.getByRole('status').filter({ hasText: 'was not changed' })).toContainText(
        `octo-org/secret-sauce was not changed. ${reason}`,
      )
      await expect(secretSwitch(page)).toHaveAttribute('aria-checked', 'false')
    })
  }

  test('the page fits a 320 pixel wide screen, with cards instead of a table', async ({
    page,
    baseURL,
  }) => {
    await fakeDashboard(page, baseURL ?? '')
    await page.setViewportSize({ width: 320, height: 640 })
    await openRepositories(page)
    await expect(secretSwitch(page)).toBeVisible()

    await expect(page.getByRole('table')).toHaveCount(0)
    await expect(page.getByRole('list', { name: 'Repositories of octo-org' })).toBeVisible()
    const overflow = await page.evaluate(
      () => document.documentElement.scrollWidth - document.documentElement.clientWidth,
    )
    expect(overflow).toBeLessThanOrEqual(0)
  })

  test('a wide screen shows a table of the repositories', async ({ page, baseURL }) => {
    await fakeDashboard(page, baseURL ?? '')
    await openRepositories(page)

    const table = page.getByRole('table', { name: 'Repositories of octo-org' })
    await expect(table.getByRole('rowheader')).toHaveText([
      'octo-org/api',
      'octo-org/secret-sauce',
      'octo-org/docs',
    ])
  })
})

test('a chosen theme applies at once and survives a reload', async ({ page, baseURL }) => {
  await fakeSignIn(page, baseURL ?? '')
  await page.emulateMedia({ colorScheme: 'light' })
  await page.goto('/#/settings')
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('Preferences')

  // The page is drawn in its dark colours although the system is light.
  const app = page.locator('#app > div')
  await expect(app).toHaveCSS('background-color', 'rgb(255, 255, 255)')
  await page.getByRole('radio', { name: 'Dark' }).check()
  await expect(page.locator('html')).toHaveClass(/\bdark\b/)
  await expect(app).not.toHaveCSS('background-color', 'rgb(255, 255, 255)')

  await page.reload()
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('Preferences')
  await expect(page.getByRole('radio', { name: 'Dark' })).toBeChecked()
  await expect(page.locator('html')).toHaveClass(/\bdark\b/)
})

test('a light theme chosen on a dark system draws the page in light colours', async ({
  page,
  baseURL,
}) => {
  await fakeSignIn(page, baseURL ?? '')
  await page.emulateMedia({ colorScheme: 'dark' })
  await page.goto('/#/settings')
  const app = page.locator('#app > div')
  await expect(app).not.toHaveCSS('background-color', 'rgb(255, 255, 255)')

  await page.getByRole('radio', { name: 'Light' }).check()

  await expect(page.locator('html')).not.toHaveClass(/\bdark\b/)
  await expect(app).toHaveCSS('background-color', 'rgb(255, 255, 255)')
})
