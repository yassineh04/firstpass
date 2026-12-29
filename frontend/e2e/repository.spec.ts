import { fakeDashboard, fakeSignIn } from './fakeApi'
import { expect, test } from './fixtures'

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

  test('the metrics tab shows the quota, charts in words, and their tables on demand', async ({
    page,
    baseURL,
  }) => {
    await fakeDashboard(page, baseURL ?? '')
    await page.goto('/#/repos/201')
    const metricsTab = page.getByRole('tab', { name: 'Metrics' })
    await metricsTab.click()

    await expect(page).toHaveURL(/\/#\/repos\/201\/metrics$/)
    const panel = page.getByRole('tabpanel', { name: 'Metrics' })
    await expect(panel).toContainText('Reviews today: 3 of 20.')
    await expect(panel.getByRole('heading', { level: 3 })).toHaveText([
      'Reviews per week',
      'Findings by severity',
      'Findings by category',
    ])
    await expect(panel.getByText(/^\d+ reviews over these 4 weeks; the busiest week/)).toBeVisible()
    await expect(panel.getByRole('table')).toHaveCount(0)

    // The table opens from the keyboard, under the summary of its chart.
    const toggle = panel.getByText('Show the data of “Reviews per week” as a table')
    await toggle.focus()
    await page.keyboard.press('Enter')
    const weekly = panel.getByRole('table', { name: 'Reviews per week' })
    await expect(weekly.getByRole('row')).toHaveCount(5)

    await panel.getByRole('radio', { name: 'Last 12 weeks' }).check()
    await expect(weekly.getByRole('row')).toHaveCount(13)
    await expect(panel.getByText(/^\d+ reviews over these 12 weeks/)).toBeVisible()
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

  test('a review shows its findings by file, with words for severities and feedback', async ({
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
    await expect(critical).toContainText('Feedback: accepted')
    await expect(
      critical.getByRole('link', { name: 'The comment on line 42, on GitHub' }),
    ).toHaveAttribute('href', 'https://github.com/octo-org/api/pull/12#discussion_r900')
    const summarized = page.getByRole('article', { name: 'The name hides what the value holds' })
    await expect(summarized).toContainText('In the review summary')
    await expect(summarized).not.toContainText('Feedback')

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
})
