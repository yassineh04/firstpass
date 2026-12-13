import process from 'node:process'
import { defineConfig, devices } from '@playwright/test'

const isCI = !!process.env.CI
// The public site (ADR 0019): the build made with VITE_PUBLIC_ONLY=true, tested on its own.
const isPublicSite = !!process.env.PUBLIC_SITE
// CI and the public site test a production build, served by `vite preview`.
const isBuild = isCI || isPublicSite

/**
 * End-to-end and accessibility tests. See https://playwright.dev/docs/test-configuration.
 * Chromium, Firefox and WebKit, the engines of the browsers the dashboard supports.
 */
export default defineConfig({
  testDir: './e2e',
  ...(isPublicSite ? { testMatch: 'publicSite.spec.ts' } : { testIgnore: 'publicSite.spec.ts' }),
  timeout: 30_000,
  expect: { timeout: 5_000 },
  forbidOnly: isCI,
  retries: isCI ? 2 : 0,
  workers: isCI ? 1 : undefined,
  reporter: isCI ? [['github'], ['html', { open: 'never' }]] : [['html', { open: 'never' }]],
  use: {
    baseURL: isBuild ? 'http://localhost:4173' : 'http://localhost:5173',
    locale: 'en-US',
    trace: 'on-first-retry',
  },
  projects: [
    { name: 'chromium', use: { ...devices['Desktop Chrome'] } },
    { name: 'firefox', use: { ...devices['Desktop Firefox'] } },
    { name: 'webkit', use: { ...devices['Desktop Safari'] } },
  ],
  webServer: {
    command: isBuild ? 'npm run preview' : 'npm run dev',
    port: isBuild ? 4173 : 5173,
    reuseExistingServer: !isCI,
  },
})
