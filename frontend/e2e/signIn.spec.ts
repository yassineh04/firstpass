import { expect, test } from '@playwright/test'

import { fakeSignIn } from './fakeApi'

test('signing in goes through GitHub and opens the repositories, signing out goes back home', async ({
  page,
  baseURL,
}) => {
  await fakeSignIn(page, baseURL ?? '')
  await page.goto('/')

  await page.getByRole('main').getByRole('button', { name: 'Sign in with GitHub' }).click()

  await expect(page.getByRole('heading', { level: 1 })).toHaveText('My repositories')
  await expect(page).toHaveURL(/\/#\/repos$/)
  await expect(page.getByRole('banner')).toContainText('Signed in as octocat')

  await page.getByRole('button', { name: 'Sign out' }).click()

  await expect(page.getByRole('heading', { level: 1 })).toHaveText(
    'AI first-pass code review for GitHub',
  )
  await expect(
    page.getByRole('banner').getByRole('button', { name: 'Sign in with GitHub' }),
  ).toBeVisible()
})

test('opening a protected page while signed out signs in, then comes back to it', async ({
  page,
  baseURL,
}) => {
  await fakeSignIn(page, baseURL ?? '')

  await page.goto('/#/repos')

  await expect(page.getByRole('heading', { level: 1 })).toHaveText('My repositories')
  await expect(page).toHaveURL(/\/#\/repos$/)
})

test('a refused sign-in is explained, with a way to try again', async ({ page }) => {
  await page.goto('/#/auth?error=denied')

  await expect(page.getByRole('alert')).toContainText(
    'FirstPass was not authorized on GitHub, so you are not signed in.',
  )
  await expect(page.getByRole('alert').getByRole('button', { name: 'Sign in again' })).toBeVisible()
  await expect(page).toHaveURL(/\/#\/auth$/)
})
