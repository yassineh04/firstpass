import AxeBuilder from '@axe-core/playwright'
import { expect, test } from '@playwright/test'

import { fakeSignIn } from './fakeApi'

const WCAG_21_AA = ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa']

const pages = [
  { name: 'home', path: '/', heading: 'AI first-pass code review for GitHub' },
  { name: 'how it works', path: '/#/how-it-works', heading: 'How FirstPass works' },
  { name: 'sign-in error', path: '/#/auth?error=denied', heading: 'Signing in' },
  { name: 'repositories', path: '/#/repos', heading: 'My repositories' },
  { name: 'not found', path: '/#/does-not-exist', heading: 'Page not found' },
]

for (const colorScheme of ['light', 'dark'] as const) {
  for (const { name, path, heading } of pages) {
    test(`${name} page has no WCAG 2.1 AA violations in ${colorScheme} mode`, async ({
      page,
      baseURL,
    }) => {
      await fakeSignIn(page, baseURL ?? '')
      await page.emulateMedia({ colorScheme })
      await page.goto(path)
      await expect(page.getByRole('heading', { level: 1 })).toHaveText(heading)

      const results = await new AxeBuilder({ page }).withTags(WCAG_21_AA).analyze()

      expect(results.violations).toEqual([])
    })
  }
}

test('the home page fits a 320 pixel wide screen without scrolling sideways', async ({ page }) => {
  await page.setViewportSize({ width: 320, height: 640 })
  await page.goto('/')
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible()

  const overflow = await page.evaluate(
    () => document.documentElement.scrollWidth - document.documentElement.clientWidth,
  )

  expect(overflow).toBeLessThanOrEqual(0)
})
