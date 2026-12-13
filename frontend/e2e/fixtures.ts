import { expect, test as base } from '@playwright/test'

export { expect }

/**
 * Playwright's test, which also fails when the page's Content Security Policy blocks anything.
 * The production build has a policy, the dev server none, so CI checks every flow against it.
 */
export const test = base.extend<{ securityPolicyViolations: string[] }>({
  securityPolicyViolations: [
    async ({ page }, use) => {
      const violations: string[] = []
      // Both are set again for each new document, so sign-in redirects are covered too.
      await page.exposeFunction('reportSecurityPolicyViolation', (violation: string) => {
        violations.push(violation)
      })
      await page.addInitScript(() => {
        document.addEventListener('securitypolicyviolation', (event) => {
          const report = (
            window as unknown as { reportSecurityPolicyViolation(text: string): void }
          ).reportSecurityPolicyViolation
          void report(`${event.effectiveDirective} blocked ${event.blockedURI}`)
        })
      })
      await use(violations)
      expect(violations, 'what the Content Security Policy blocked').toEqual([])
    },
    { auto: true },
  ],
})
