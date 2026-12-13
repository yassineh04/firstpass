import AxeBuilder from '@axe-core/playwright'
import { expect, test } from '@playwright/test'

import { fakeDashboard, fakeSignIn } from './fakeApi'

const WCAG_21_AA = ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa']

const pages = [
  { name: 'home', path: '/', heading: 'AI first-pass code review for GitHub' },
  { name: 'how it works', path: '/#/how-it-works', heading: 'How FirstPass works' },
  { name: 'sign-in error', path: '/#/auth?error=denied', heading: 'Signing in' },
  { name: 'repositories', path: '/#/repos', heading: 'My repositories' },
  { name: 'preferences', path: '/#/settings', heading: 'Preferences' },
  { name: 'repository reviews', path: '/#/repos/201', heading: 'octo-org/api' },
  { name: 'repository settings', path: '/#/repos/201/settings', heading: 'octo-org/api' },
  { name: 'review detail', path: '/#/reviews/run-1', heading: 'Review of pull request #12' },
  { name: 'not found', path: '/#/does-not-exist', heading: 'Page not found' },
]

for (const colorScheme of ['light', 'dark'] as const) {
  for (const { name, path, heading } of pages) {
    test(`${name} page has no WCAG 2.1 AA violations in ${colorScheme} mode`, async ({
      page,
      baseURL,
    }) => {
      await fakeSignIn(page, baseURL ?? '')
      await fakeDashboard(page, baseURL ?? '')
      await page.emulateMedia({ colorScheme })
      await page.goto(path)
      await expect(page.getByRole('heading', { level: 1 })).toHaveText(heading)
      // Wait for the data, so the checks see the page as it is used.
      await expect(page.getByRole('status').filter({ hasText: /^Loading/ })).toHaveCount(0)

      const results = await new AxeBuilder({ page }).withTags(WCAG_21_AA).analyze()

      expect(results.violations).toEqual([])
    })
  }

  test(`the consent dialog has no WCAG 2.1 AA violations in ${colorScheme} mode`, async ({
    page,
    baseURL,
  }) => {
    await fakeSignIn(page, baseURL ?? '')
    await fakeDashboard(page, baseURL ?? '')
    await page.emulateMedia({ colorScheme })
    await page.goto('/#/repos')
    await page.getByRole('switch', { name: 'Reviews for octo-org/secret-sauce' }).click()
    await expect(page.getByRole('dialog')).toBeVisible()

    const results = await new AxeBuilder({ page }).withTags(WCAG_21_AA).analyze()

    expect(results.violations).toEqual([])
  })
}

test('the settings form showing errors has no WCAG 2.1 AA violations', async ({
  page,
  baseURL,
  browserName,
}) => {
  test.skip(
    browserName === 'firefox',
    "Playwright's Firefox crashes while axe checks this page after a field changes; Chromium and WebKit run this check.",
  )
  await fakeSignIn(page, baseURL ?? '')
  await fakeDashboard(page, baseURL ?? '')
  await page.goto('/#/repos/201/settings')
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
  await fakeSignIn(page, baseURL ?? '')
  await fakeDashboard(page, baseURL ?? '')
  await page.emulateMedia({ colorScheme: 'light' })
  await page.goto('/#/settings')
  await page.getByRole('radio', { name: 'Dark' }).check()
  await page
    .getByRole('navigation', { name: 'Main' })
    .getByRole('link', { name: 'My repositories' })
    .click()
  await expect(page.getByRole('switch', { name: 'Reviews for octo-org/api' })).toBeVisible()

  const results = await new AxeBuilder({ page }).withTags(WCAG_21_AA).analyze()

  expect(results.violations).toEqual([])
})

test('the home page fits a 320 pixel wide screen without scrolling sideways', async ({ page }) => {
  await page.setViewportSize({ width: 320, height: 640 })
  await page.goto('/')
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible()

  const overflow = await page.evaluate(
    () => document.documentElement.scrollWidth - document.documentElement.clientWidth,
  )

  expect(overflow).toBeLessThanOrEqual(0)
})
