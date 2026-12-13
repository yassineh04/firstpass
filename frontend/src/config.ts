import { readConfig } from './appConfig'

/** The settings this build was made with (src/appConfig.ts). */
export const config = readConfig(import.meta.env)
