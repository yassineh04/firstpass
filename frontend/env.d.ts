/// <reference types="vite/client" />

/** The dashboard settings read when the app is built; none of them is secret (src/config.ts). */
interface ImportMetaEnv {
  readonly VITE_API_BASE_URL?: string
  readonly VITE_GITHUB_APP_SLUG?: string
}

interface ImportMeta {
  readonly env: ImportMetaEnv
}
