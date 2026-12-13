import { ApiError, NETWORK_ERROR, readProblem } from './problem'
import type { paths } from './schema'

/**
 * A small typed client for the dashboard API (ADR 0018). Routes, parameters, bodies and answers all
 * come from the types generated from the API contract, so a change to the API that the dashboard
 * does not follow fails the type check.
 */

/** The HTTP methods the dashboard uses, as the generated types name them. */
export type Method = 'get' | 'post' | 'put' | 'patch'

/** The routes of the contract that accept this method. */
export type RouteWith<M extends Method> = {
  [R in keyof paths]: paths[R][M] extends { responses: unknown } ? R : never
}[keyof paths]

type Operation<R extends keyof paths, M extends Method> = NonNullable<paths[R][M]>

type JsonOf<Content> = Content extends { content: { 'application/json': infer Body } }
  ? Body
  : never

/** What a successful call gives back: the JSON of a 200 answer, or nothing for a 204. */
export type AnswerOf<Op> = Op extends { responses: { 200: infer Ok } }
  ? JsonOf<Ok>
  : Op extends { responses: { 204: unknown } }
    ? undefined
    : never

/** The path parameters, query parameters and JSON body of a call, as the contract types them. */
export interface CallOptions<Op> {
  path?: Op extends { parameters: { path: infer Path } } ? Path : never
  query?: Op extends { parameters: { query?: infer Query } } ? Query : never
  body?: Op extends { requestBody: { content: { 'application/json': infer Body } } } ? Body : never
}

export interface ApiClientOptions {
  /** Where the API runs, such as http://127.0.0.1:8081 on this machine. */
  baseUrl: string
  /** The session token, or null when signed out. */
  token: () => string | null
  /** Called when the API refuses the token that was sent: the session has ended. */
  onUnauthorized: () => void
  /** Replaces the browser's fetch, for tests. */
  fetch?: typeof globalThis.fetch
}

function urlOf(baseUrl: string, route: string, path?: object, query?: object): string {
  const params = (path ?? {}) as Record<string, unknown>
  const filled = route.replace(/\{(\w+)\}/g, (_placeholder, name: string) => {
    const value = params[name]
    if (value === undefined || value === null) {
      throw new Error(`Missing path parameter ${name} for ${route}`)
    }
    return encodeURIComponent(String(value))
  })
  const search = new URLSearchParams()
  for (const [name, value] of Object.entries(query ?? {})) {
    if (value !== undefined && value !== null) {
      search.set(name, String(value))
    }
  }
  const queryString = search.toString()
  return `${baseUrl.replace(/\/+$/, '')}${filled}${queryString ? `?${queryString}` : ''}`
}

export function createApiClient(options: ApiClientOptions) {
  // Looked up at each call, so a fetch replaced after the client was made is still used.
  const send: typeof globalThis.fetch = (input, init) =>
    (options.fetch ?? globalThis.fetch)(input, init)

  /** Calls a route of the contract; a failure throws an ApiError with the stable error code. */
  async function call<M extends Method, R extends RouteWith<M>>(
    method: M,
    route: R,
    request: CallOptions<Operation<R, M>> = {},
  ): Promise<AnswerOf<Operation<R, M>>> {
    const url = urlOf(options.baseUrl, route, request.path, request.query)
    const token = options.token()
    const headers = new Headers()
    if (token) {
      headers.set('Authorization', `Bearer ${token}`)
    }
    if (request.body !== undefined) {
      headers.set('Content-Type', 'application/json')
    }

    let response: Response
    try {
      response = await send(url, {
        method: method.toUpperCase(),
        headers,
        body: request.body === undefined ? undefined : JSON.stringify(request.body),
      })
    } catch {
      throw new ApiError(0, NETWORK_ERROR)
    }

    if (response.status === 401 && token) {
      options.onUnauthorized()
    }
    if (!response.ok) {
      throw await readProblem(response)
    }
    return (response.status === 204 ? undefined : await response.json()) as AnswerOf<
      Operation<R, M>
    >
  }

  return { call }
}

export type ApiClient = ReturnType<typeof createApiClient>
