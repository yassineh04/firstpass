/**
 * Settings that differ between this machine and the published dashboard, read from VITE_ variables
 * when the app is built (frontend/.env.example). None of them is secret: they end up in the page.
 */
export interface AppConfig {
  /** Where the API runs, without a trailing slash. */
  apiBaseUrl: string
  /** The page where people install the GitHub App, or null when no app is configured. */
  installUrl: string | null
}

export interface ConfigSource {
  VITE_API_BASE_URL?: string
  VITE_GITHUB_APP_SLUG?: string
}

/** The API of ./gradlew :api:bootRun, which listens on this machine only (ADR 0016). */
const LOCAL_API = 'http://127.0.0.1:8081'

/** The name of the app in its public page URL, github.com/apps/<slug>. */
const APP_SLUG = /^[A-Za-z0-9][A-Za-z0-9-]*$/

export function readConfig(source: ConfigSource): AppConfig {
  const apiBaseUrl = source.VITE_API_BASE_URL?.trim() || LOCAL_API
  const protocol = URL.canParse(apiBaseUrl) ? new URL(apiBaseUrl).protocol : null
  if (protocol !== 'http:' && protocol !== 'https:') {
    throw new Error(`VITE_API_BASE_URL must be an http or https URL, not "${apiBaseUrl}"`)
  }
  const slug = source.VITE_GITHUB_APP_SLUG?.trim() ?? ''
  return {
    apiBaseUrl: apiBaseUrl.replace(/\/+$/, ''),
    // The install link that GitHub documents for a public app (sharing your GitHub App).
    installUrl: APP_SLUG.test(slug) ? `https://github.com/apps/${slug}/installations/new` : null,
  }
}

export const config = readConfig(import.meta.env)
