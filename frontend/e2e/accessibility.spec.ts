import AxeBuilder from '@axe-core/playwright'
import type { Page } from '@playwright/test'

import { fakeDashboard, fakeSignIn } from './fakeApi'
import { expect, test } from './fixtures'
import { horizontalOverflow, LAPTOP, PHONE, TABLET, WCAG_21_AA } from './screens'

const pages = [
  { name: 'home', path: '/', heading: 'AI first-pass code review for GitHub' },
  { name: 'how it works', path: '/#/how-it-works', heading: 'How FirstPass works' },
  { name: 'sign-in error', path: '/#/auth?error=denied', heading: 'Signing in' },
  { name: 'repositories', path: '/#/repos', heading: 'My repositories' },
  { name: 'preferences', path: '/#/settings', heading: 'Preferences' },
  { name: 'repository reviews', path: '/#/repos/201', heading: 'octo-org/api' },
  { name: 'repository settings', path: '/#/repos/201/settings', heading: 'octo-org/api' },
  { name: 'repository metrics', path: '/#/repos/201/metrics', heading: 'octo-org/api' },
  { name: 'review detail', path: '/#/reviews/run-1', heading: 'Review of pull request #12' },
  { name: 'not found', path: '/#/does-not-exist', heading: 'Page not found' },
]

/** Opens a page as a signed-in user and waits for its data, so checks see it as it is used. */
async function open(page: Page, baseURL: string | undefined, path: string, heading: string) {
  await fakeSignIn(page, baseURL ?? '')
  await fakeDashboard(page, baseURL ?? '')
  await page.goto(path)
  await expect(page.getByRole('heading', { level: 1 })).toHaveText(heading)
  await expect(page.getByRole('status').filter({ hasText: /^Loading/ })).toHaveCount(0)
}

/** Opens the dialog that asks for consent before a private repository is reviewed. */
async function openConsentDialog(page: Page, baseURL: string | undefined) {
  await open(page, baseURL, '/#/repos', 'My repositories')
  await page.getByRole('switch', { name: 'Reviews for octo-org/secret-sauce' }).click()
  await expect(page.getByRole('dialog')).toBeVisible()
}

/** Declares the axe checks of every page and of the consent dialog, in light and dark mode. */
function checkEveryPageAt(viewport: { width: number; height: number }) {
  test.use({ viewport })

  for (const colorScheme of ['light', 'dark'] as const) {
    for (const { name, path, heading } of pages) {
      test(`${name} page has no WCAG 2.1 AA violations in ${colorScheme} mode`, async ({
        page,
        baseURL,
      }) => {
        await page.emulateMedia({ colorScheme })
        await open(page, baseURL, path, heading)

        const results = await new AxeBuilder({ page }).withTags(WCAG_21_AA).analyze()

        expect(results.violations).toEqual([])
      })
    }

    test(`the consent dialog has no WCAG 2.1 AA violations in ${colorScheme} mode`, async ({
      page,
      baseURL,
    }) => {
      await page.emulateMedia({ colorScheme })
      await openConsentDialog(page, baseURL)

      const results = await new AxeBuilder({ page }).withTags(WCAG_21_AA).analyze()

      expect(results.violations).toEqual([])
    })
  }
}

test.describe('on a phone screen', { tag: '@chromium-only' }, () => {
  checkEveryPageAt(PHONE)
})

test.describe('on a tablet screen', { tag: '@chromium-only' }, () => {
  checkEveryPageAt(TABLET)
})

test.describe('on a laptop screen', () => {
  checkEveryPageAt(LAPTOP)
})

test.describe('on a 320 pixel wide screen', () => {
  test.use({ viewport: PHONE })

  for (const { name, path, heading } of pages) {
    test(`${name} page fits without scrolling sideways`, async ({ page, baseURL }) => {
      await open(page, baseURL, path, heading)

      expect(await horizontalOverflow(page)).toBeLessThanOrEqual(0)
    })
  }

  test('the consent dialog fits without scrolling sideways', async ({ page, baseURL }) => {
    await openConsentDialog(page, baseURL)

    const dialog = await page.getByRole('dialog').evaluate((element) => {
      const { left, right } = element.getBoundingClientRect()
      return {
        left,
        right,
        screen: document.documentElement.clientWidth,
        inside: element.scrollWidth - element.clientWidth,
      }
    })
    expect(dialog.left).toBeGreaterThanOrEqual(0)
    expect(dialog.right).toBeLessThanOrEqual(dialog.screen)
    expect(dialog.inside).toBeLessThanOrEqual(0)
  })
})

test('the settings form showing errors has no WCAG 2.1 AA violations', async ({
  page,
  baseURL,
  browserName,
}) => {
  test.skip(
    browserName === 'firefox',
    "Playwright's Firefox crashes while axe checks this page after a field changes; Chromium and WebKit run this check.",
  )
  await open(page, baseURL, '/#/repos/201/settings', 'octo-org/api')
  await page.getByLabel('Most comments on lines').fill('99')
  await page.getByRole('button', { name: 'Save the settings' }).click()
  await expect(page.getByRole('group', { name: /Nothing was saved/ })).toBeVisible()

  const results = await new AxeBuilder({ page }).withTags(WCAG_21_AA).analyze()

  expect(results.violations).toEqual([])
})

test('a dark theme chosen on a light system has no WCAG 2.1 AA violations', async ({
  page,
  baseURL,
}) => {
  await page.emulateMedia({ colorScheme: 'light' })
  await open(page, baseURL, '/#/settings', 'Preferences')
  await page.getByRole('radio', { name: 'Dark' }).check()
  await page
    .getByRole('navigation', { name: 'Main' })
    .getByRole('link', { name: 'My repositories' })
    .click()
  await expect(page.getByRole('switch', { name: 'Reviews for octo-org/api' })).toBeVisible()

  const results = await new AxeBuilder({ page }).withTags(WCAG_21_AA).analyze()

  expect(results.violations).toEqual([])
})

for (const [screen, viewport] of [
  ['phone', PHONE],
  ['laptop', LAPTOP],
] as const) {
  test(`the metrics with every table open have no WCAG 2.1 AA violations on a ${screen} screen`, async ({
    page,
    baseURL,
  }) => {
    await page.setViewportSize(viewport)
    await open(page, baseURL, '/#/repos/201/metrics', 'octo-org/api')
    // axe skips what a closed disclosure hides: open every table first.
    for (const toggle of await page.getByText(/^Show the data of/).all()) {
      await toggle.click()
    }
    await expect(page.locator('details[open]')).toHaveCount(3)

    const results = await new AxeBuilder({ page }).withTags(WCAG_21_AA).analyze()

    expect(results.violations).toEqual([])
    expect(await horizontalOverflow(page)).toBeLessThanOrEqual(0)
  })
}
