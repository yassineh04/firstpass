import type { Page } from '@playwright/test'

/** The rules axe checks: WCAG 2.1, levels A and AA. */
export const WCAG_21_AA = ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa']

/*
 * The three screen sizes every page is checked at. 320 CSS pixels is the width WCAG 1.4.10
 * (Reflow) asks content to fit without scrolling sideways; below 40rem, tables become cards.
 * Checks tagged @chromium-only run in Chromium alone (playwright.config.ts): which layout a page
 * uses depends on the screen's width, not on the browser engine.
 */
export const PHONE = { width: 320, height: 640 }
export const TABLET = { width: 768, height: 1024 }
export const LAPTOP = { width: 1280, height: 720 }

/** How many pixels the page is wider than the screen: 0 or less means no sideways scrolling. */
export function horizontalOverflow(page: Page): Promise<number> {
  return page.evaluate(
    () => document.documentElement.scrollWidth - document.documentElement.clientWidth,
  )
}
