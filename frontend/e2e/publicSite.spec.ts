import AxeBuilder from '@axe-core/playwright'

import { expect, test } from './fixtures'

// Runs on the public build only (PUBLIC_SITE=1 in playwright.config.ts, ADR 0019).
const WCAG_21_AA = ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa']

test('the home page says where the dashboard runs, and offers no sign-in', async ({ page }) => {
  await page.goto('/')

  await expect(page.getByRole('heading', { level: 1 })).toHaveText(
    'AI first-pass code review for GitHub',
  )
  await expect(page.getByText('For now, the dashboard runs on your own computer')).toBeVisible()
  await expect(
    page.getByRole('link', { name: 'How to run FirstPass on your computer (README on GitHub)' }),
  ).toHaveAttribute('href', 'https://github.com/yassineh04/firstpass#readme')
  await expect(page.getByRole('button', { name: 'Sign in with GitHub' })).toHaveCount(0)
  await expect(page.locator('meta[http-equiv="Content-Security-Policy"]')).toHaveAttribute(
    'content',
    /connect-src 'none';/,
  )
})

test('a page that needs the API leads to the home page', async ({ page }) => {
  await page.goto('/#/repos/201/settings')

  await expect(page.getByRole('heading', { level: 1 })).toHaveText(
    'AI first-pass code review for GitHub',
  )
  await expect(page).toHaveURL(/#\/$/)
})

const pages = [
  { name: 'home', path: '/', heading: 'AI first-pass code review for GitHub' },
  { name: 'how it works', path: '/#/how-it-works', heading: 'How FirstPass works' },
  { name: 'not found', path: '/#/does-not-exist', heading: 'Page not found' },
]

for (const colorScheme of ['light', 'dark'] as const) {
  for (const { name, path, heading } of pages) {
    test(`the public ${name} page has no WCAG 2.1 AA violations in ${colorScheme} mode`, async ({
      page,
    }) => {
      await page.emulateMedia({ colorScheme })
      await page.goto(path)
      await expect(page.getByRole('heading', { level: 1 })).toHaveText(heading)

      const results = await new AxeBuilder({ page }).withTags(WCAG_21_AA).analyze()

      expect(results.violations).toEqual([])
    })
  }
}
