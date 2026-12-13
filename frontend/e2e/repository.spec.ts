import { expect, test } from '@playwright/test'

import { fakeDashboard, fakeSignIn } from './fakeApi'

test.describe('a repository', () => {
  test.beforeEach(async ({ page, baseURL }) => {
    await fakeSignIn(page, baseURL ?? '')
  })

  test('opens from my repositories, and its tabs work with the keyboard', async ({
    page,
    baseURL,
  }) => {
    await fakeDashboard(page, baseURL ?? '')
    await page.goto('/#/repos')
    await page.getByRole('link', { name: 'octo-org/api' }).click()

    await expect(page.getByRole('heading', { level: 1 })).toHaveText('octo-org/api')
    const tabs = page.getByRole('tablist', { name: 'Repository sections' })
    const reviewsTab = tabs.getByRole('tab', { name: 'Reviews' })
    const settingsTab = tabs.getByRole('tab', { name: 'Settings' })
    await expect(reviewsTab).toHaveAttribute('aria-selected', 'true')

    await reviewsTab.focus()
    await page.keyboard.press('ArrowRight')
    await expect(settingsTab).toBeFocused()
    await expect(page).toHaveURL(/\/#\/repos\/201$/)
    await page.keyboard.press('Enter')

    await expect(page).toHaveURL(/\/#\/repos\/201\/settings$/)
    await expect(settingsTab).toHaveAttribute('aria-selected', 'true')
    await expect(settingsTab).toBeFocused()
    await expect(page.getByRole('tabpanel', { name: 'Settings' })).toContainText('Settings in use')

    await page.keyboard.press('Home')
    await expect(reviewsTab).toBeFocused()
    await page.keyboard.press('Space')
    await expect(page).toHaveURL(/\/#\/repos\/201$/)
    await expect(page.getByRole('tabpanel', { name: 'Reviews' })).toContainText('Pull request #12')
  })

  test('loads more reviews, with the focus on the first new one, then says the list ends', async ({
    page,
    baseURL,
  }) => {
    await fakeDashboard(page, baseURL ?? '')
    await page.goto('/#/repos/201')

    await page.getByRole('button', { name: 'Load more reviews' }).click()

    await expect(page.getByRole('link', { name: 'Pull request #11' })).toBeFocused()
    await expect(page.getByRole('button', { name: 'Load more reviews' })).toHaveCount(0)
    await expect(page.getByText('End of the list: 2 reviews.')).toBeVisible()
  })

  test('a review shows its findings by file, with words for severities', async ({
    page,
    baseURL,
  }) => {
    await fakeDashboard(page, baseURL ?? '')
    await page.goto('/#/repos/201')

    await page.getByRole('link', { name: 'Pull request #12' }).click()

    const heading = page.getByRole('heading', { level: 1 })
    await expect(heading).toHaveText('Review of pull request #12')
    await expect(heading).toBeFocused()
    await expect(page.getByRole('heading', { level: 3 })).toHaveText([
      'src/orders.ts',
      'src/total.ts',
    ])
    const critical = page.getByRole('article', { name: 'The query is built from user input' })
    await expect(critical).toContainText('Critical')
    await expect(critical).toContainText('Lines 40 to 42')
    await expect(critical.locator('pre')).toHaveText(
      'db.query("SELECT * FROM orders WHERE id = ?", [orderId])',
    )
    await expect(
      page.getByRole('article', { name: 'The name hides what the value holds' }),
    ).toContainText('In the review summary')

    await page.getByRole('link', { name: 'Back to the reviews of octo-org/api' }).click()
    await expect(page.getByRole('heading', { level: 1 })).toHaveText('octo-org/api')
  })

  test('an admin saves settings; a wrong one is listed at the top and leads to its field', async ({
    page,
    baseURL,
  }) => {
    const { saves } = await fakeDashboard(page, baseURL ?? '')
    await page.goto('/#/repos/201/settings')
    await expect(page.getByText('The .firstpass.yml file sets this setting')).toBeVisible()

    await page.getByLabel('Review language').selectOption('fr')
    const maxComments = page.getByLabel('Most comments on lines')
    await maxComments.fill('99')
    await page.getByRole('button', { name: 'Save the settings' }).click()

    const summary = page.getByRole('group', { name: 'Nothing was saved. Fix these settings:' })
    await expect(summary).toBeFocused()
    await expect(maxComments).toHaveAttribute('aria-invalid', 'true')
    await expect(maxComments).toHaveAccessibleDescription(/Enter a whole number from 0 to 50\./)
    await summary
      .getByRole('link', { name: 'Most comments on lines: Enter a whole number from 0 to 50.' })
      .click()
    await expect(maxComments).toBeFocused()

    await maxComments.fill('7')
    await page.getByRole('button', { name: 'Save the settings' }).click()

    await expect(page.getByRole('status').filter({ hasText: 'Settings saved.' })).toBeVisible()
    await expect(summary).toHaveCount(0)
    expect(saves).toEqual([
      { language: 'fr', max_comments: 99 },
      { language: 'fr', max_comments: 7 },
    ])
  })

  test('the pages fit a 320 pixel wide screen', async ({ page, baseURL }) => {
    await fakeDashboard(page, baseURL ?? '')
    await page.setViewportSize({ width: 320, height: 640 })

    for (const path of ['/#/repos/201', '/#/repos/201/settings', '/#/reviews/run-1']) {
      await page.goto(path)
      await expect(page.getByRole('heading', { level: 1 })).not.toHaveText(/^(Repository|Review)$/)
      const overflow = await page.evaluate(
        () => document.documentElement.scrollWidth - document.documentElement.clientWidth,
      )
      expect(overflow, path).toBeLessThanOrEqual(0)
    }
  })
})
