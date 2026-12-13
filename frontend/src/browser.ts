/**
 * Leaves the dashboard for another page, such as the sign-in that goes through the API to GitHub.
 * Kept in its own module so tests can replace it.
 */
export function leaveTo(url: string): void {
  window.location.assign(url)
}
