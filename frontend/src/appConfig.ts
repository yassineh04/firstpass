/**
 * Settings that differ between this machine and the published site, read from VITE_ variables
 * when the app is built (frontend/.env.example). None of them is secret: they end up in the page.
 * This module only reads them, so the Vite config can use it too (src/config.ts holds the values).
 */
export interface AppConfig {
  /** Where the API runs, without a trailing slash. */
  apiBaseUrl: string
  /** The page where people install the GitHub App, or null when no app is configured. */
  installUrl: string | null
  /** The public site, which has no API: only the public pages, and no sign-in (ADR 0019). */
  publicOnly: boolean
}

export interface ConfigSource {
  VITE_API_BASE_URL?: string
  VITE_GITHUB_APP_SLUG?: string
  VITE_PUBLIC_ONLY?: string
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
    publicOnly: source.VITE_PUBLIC_ONLY?.trim() === 'true',
  }
}

/**
 * The Content Security Policy of the built page, in a meta element because GitHub Pages sets no
 * headers. Everything is refused except the page's own scripts, styles and images, and calls to
 * the API; the public pages call nothing. A meta policy ignores frame-ancestors and sandbox, so
 * framing cannot be refused here.
 */
export function contentSecurityPolicy(config: AppConfig): string {
  const api = config.publicOnly ? "'none'" : new URL(config.apiBaseUrl).origin
  return [
    "default-src 'none'",
    "script-src 'self'",
    "style-src 'self'",
    "img-src 'self'",
    `connect-src ${api}`,
    "base-uri 'none'",
    "form-action 'none'",
  ].join('; ')
}
