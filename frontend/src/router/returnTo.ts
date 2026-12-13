/**
 * The page to open after the sign-in. Same rule as the API: a dashboard route made of letters,
 * digits, /, - and _, at most 100 characters, never an address on another site.
 */
const DASHBOARD_ROUTE = /^\/(?!\/)[A-Za-z0-9/_-]{0,99}$/

export function safeReturnTo(value: string | null | undefined): string {
  return value && DASHBOARD_ROUTE.test(value) ? value : '/repos'
}
