import {
  createRouter,
  createWebHashHistory,
  type RouteRecordRaw,
  type RouterHistory,
} from 'vue-router'

import { config } from '@/config'
import HomePage from '@/pages/HomePage.vue'

import { publicPagesOnly, requireSignIn } from './guards'

declare module 'vue-router' {
  interface RouteMeta {
    /** Translation key of the page title, shown in the browser tab and announced. */
    titleKey?: string
    /** The page needs a session: a signed-out visitor is sent to sign in first. */
    requiresAuth?: boolean
    /** The page calls the API without a session, as the end of the sign-in does. */
    needsApi?: boolean
  }
}

export const routes: RouteRecordRaw[] = [
  {
    path: '/',
    name: 'home',
    component: HomePage,
    meta: { titleKey: 'pages.home.title' },
  },
  {
    path: '/how-it-works',
    name: 'how-it-works',
    component: () => import('@/pages/HowItWorksPage.vue'),
    meta: { titleKey: 'pages.howItWorks.title' },
  },
  {
    path: '/auth',
    name: 'auth',
    component: () => import('@/pages/AuthCallbackPage.vue'),
    meta: { titleKey: 'pages.auth.title', needsApi: true },
  },
  {
    path: '/repos',
    name: 'repos',
    component: () => import('@/pages/ReposPage.vue'),
    meta: { titleKey: 'pages.repos.title', requiresAuth: true },
  },
  {
    // One page with a tab per child route, so each tab has its own address.
    path: '/repos/:repoId(\\d+)',
    component: () => import('@/pages/RepositoryPage.vue'),
    meta: { titleKey: 'pages.repository.title', requiresAuth: true },
    children: [
      {
        path: '',
        name: 'repository-reviews',
        component: () => import('@/pages/RepositoryReviewsTab.vue'),
      },
      {
        path: 'settings',
        name: 'repository-settings',
        component: () => import('@/pages/RepositorySettingsTab.vue'),
      },
      {
        path: 'metrics',
        name: 'repository-metrics',
        component: () => import('@/pages/RepositoryMetricsTab.vue'),
      },
    ],
  },
  {
    path: '/reviews/:runId([A-Za-z0-9_-]{1,100})',
    name: 'review',
    component: () => import('@/pages/ReviewDetailPage.vue'),
    meta: { titleKey: 'pages.review.title', requiresAuth: true },
  },
  {
    path: '/settings',
    name: 'preferences',
    component: () => import('@/pages/PreferencesPage.vue'),
    meta: { titleKey: 'pages.preferences.title', requiresAuth: true },
  },
  {
    path: '/:pathMatch(.*)*',
    name: 'not-found',
    component: () => import('@/pages/NotFoundPage.vue'),
    meta: { titleKey: 'pages.notFound.title' },
  },
]

/** The dashboard's router; the app needs Pinia first, for the sign-in guard. */
export function createAppRouter(
  // GitHub Pages cannot rewrite URLs, so routes live in the URL hash (see ADR 0010).
  history: RouterHistory = createWebHashHistory(import.meta.env.BASE_URL),
) {
  const router = createRouter({ history, routes })
  router.beforeEach(config.publicOnly ? publicPagesOnly : requireSignIn)
  return router
}
