import type { RouteLocationRaw } from 'vue-router'

/** One tab of AppTabs: the route it opens, and the route name that selects it. */
export interface AppTab {
  name: string
  label: string
  to: RouteLocationRaw
}
