import { expect, test } from '@playwright/test'

// WebKit, like Safari by default, stops only on form controls with Tab, so these tests skip it.
const WEBKIT_SKIPS_LINKS =
  'WebKit, like Safari by default, does not move the focus to links with Tab.'

test('the first Tab reaches the skip link, which moves focus to the main content', async ({
  page,
  browserName,
}) => {
  test.skip(browserName === 'webkit', WEBKIT_SKIPS_LINKS)
  await page.goto('/')

  await page.keyboard.press('Tab')
  const skipLink = page.getByRole('link', { name: 'Skip to main content' })
  await expect(skipLink).toBeFocused()
  await expect(skipLink).toBeVisible()

  await page.keyboard.press('Enter')
  await expect(page.locator('#main-content')).toBeFocused()
})

test('switching to French translates the page and survives a reload', async ({ page }) => {
  await page.goto('/')

  await page.getByLabel('Language').selectOption('fr')
  await expect(page.getByRole('heading', { level: 1 })).toHaveText(
    'Première revue de code par IA pour GitHub',
  )
  await expect(page.locator('html')).toHaveAttribute('lang', 'fr')

  await page.reload()
  await expect(page.getByLabel('Langue')).toHaveValue('fr')
  await expect(page.locator('html')).toHaveAttribute('lang', 'fr')
})

test('the not-found page links back home and focus moves to the new heading', async ({ page }) => {
  await page.goto('/#/does-not-exist')

  await page.getByRole('link', { name: 'Back to the home page' }).click()

  const heading = page.getByRole('heading', { level: 1 })
  await expect(heading).toHaveText('AI first-pass code review for GitHub')
  await expect(heading).toBeFocused()
})

test('the header is usable with the keyboard alone', async ({ page, browserName }) => {
  test.skip(browserName === 'webkit', WEBKIT_SKIPS_LINKS)
  await page.goto('/')

  await page.keyboard.press('Tab')
  await page.keyboard.press('Tab')
  await expect(page.getByRole('link', { name: 'FirstPass', exact: true })).toBeFocused()
  await page.keyboard.press('Tab')
  const howItWorks = page.getByRole('navigation', { name: 'Main' }).getByRole('link')
  await expect(howItWorks).toBeFocused()
  await page.keyboard.press('Tab')
  await expect(page.getByLabel('Language')).toBeFocused()
  await page.keyboard.press('Tab')
  await expect(
    page.getByRole('banner').getByRole('button', { name: 'Sign in with GitHub' }),
  ).toBeFocused()

  await howItWorks.focus()
  await page.keyboard.press('Enter')
  const heading = page.getByRole('heading', { level: 1 })
  await expect(heading).toHaveText('How FirstPass works')
  await expect(heading).toBeFocused()
  await expect(howItWorks).toHaveAttribute('aria-current', 'page')
})
