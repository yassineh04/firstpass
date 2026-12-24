import type { components } from './schema'

/** Short names for the schemas of the API contract that the dashboard uses. */
type Schemas = components['schemas']

export type Profile = Schemas['Profile']
export type SignedIn = Schemas['SignedIn']
export type Installation = Schemas['InstallationView']
export type Repository = Schemas['RepositoryView']
export type Permission = Repository['permission']
export type Usage = Schemas['UsageView']

export type Review = Schemas['ReviewView']
export type ReviewPage = Schemas['ReviewPageView']
export type ReviewDetail = Schemas['ReviewDetailView']
export type Finding = Schemas['FindingView']
export type Severity = Finding['severity']
export type Category = Finding['category']

export type RepositoryMetrics = Schemas['RepositoryMetricsView']
export type MetricsDay = Schemas['MetricsDayView']
export type MetricsTotals = Schemas['MetricsTotalsView']

export type RepositorySettings = Schemas['RepositorySettingsView']
export type Setting = Schemas['SettingView']
export type Expected = Schemas['ExpectedView']
export type ConfigProblem = Schemas['FileIssueView']['problem']

/** One wrong setting of a save, in the `errors` of the `invalid_settings` problem. */
export interface SettingError {
  setting?: string | null
  problem: ConfigProblem
  expected?: Expected | null
}
