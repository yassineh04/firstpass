import type { components } from './schema'

/** Short names for the schemas of the API contract that the dashboard uses. */
type Schemas = components['schemas']

export type Profile = Schemas['Profile']
export type SignedIn = Schemas['SignedIn']
