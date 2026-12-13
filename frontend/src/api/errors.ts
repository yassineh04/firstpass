/** Error codes with their own message; any other code gets the generic one. */
const KNOWN_CODES = [
  // Sent back by the API's sign-in callback, in the /auth address.
  'invalid_state',
  'denied',
  'missing_code',
  'github_unavailable',
  // Problem Details codes of the API (design 9).
  'invalid_exchange_code',
  'unauthenticated',
  'forbidden',
  'consent_required',
  'invalid_settings',
  'invalid_cursor',
  'not_found',
  'internal_error',
  // Set by the dashboard itself.
  'network_error',
  'unknown_error',
] as const

export type KnownErrorCode = (typeof KNOWN_CODES)[number]

function isKnown(code: string): code is KnownErrorCode {
  return (KNOWN_CODES as readonly string[]).includes(code)
}

/** The translation key of the message to show for an error code. */
export function errorMessageKey(code: string): `errors.${KnownErrorCode}` {
  return `errors.${isKnown(code) ? code : 'unknown_error'}`
}

export { KNOWN_CODES }
