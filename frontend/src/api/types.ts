import type { components } from './schema'

/** Short names for the schemas of the API contract that the dashboard uses. */
type Schemas = components['schemas']

export type Profile = Schemas['Profile']
export type SignedIn = Schemas['SignedIn']
export type Installation = Schemas['InstallationView']
export type Repository = Schemas['RepositoryView']
export type Permission = Repository['permission']
export type Usage = Schemas['UsageView']
