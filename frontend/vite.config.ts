import { fileURLToPath, URL } from 'node:url'

import tailwindcss from '@tailwindcss/vite'
import vue from '@vitejs/plugin-vue'
import { defineConfig, type Plugin } from 'vite'

import { contentSecurityPolicy, readConfig } from './src/appConfig.ts'

/**
 * Puts the Content Security Policy first in the built page's head, so it covers everything the
 * page loads. Only the build gets it: the dev server injects inline styles for hot reload.
 */
function contentSecurityPolicyMeta(): Plugin {
  let policy = ''
  return {
    name: 'firstpass-content-security-policy',
    apply: 'build',
    configResolved(resolved) {
      policy = contentSecurityPolicy(readConfig(resolved.env))
    },
    transformIndexHtml() {
      return [
        {
          tag: 'meta',
          attrs: { 'http-equiv': 'Content-Security-Policy', content: policy },
          injectTo: 'head-prepend',
        },
      ]
    },
  }
}

// https://vite.dev/config/
export default defineConfig({
  // Relative paths: the same build works at the root of a server and under /firstpass/ on
  // GitHub Pages, since the routes live in the URL hash (ADR 0010).
  base: './',
  plugins: [vue(), tailwindcss(), contentSecurityPolicyMeta()],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
})
