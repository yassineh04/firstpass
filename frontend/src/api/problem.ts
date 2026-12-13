/**
 * An error body in the Problem Details format (RFC 9457) that the API writes. `code` is stable and
 * picks the translated message; `title` and `detail` are in English, for developers.
 */
export interface Problem {
  type?: string
  title?: string
  status?: number
  detail?: string
  code?: string
  errors?: unknown[]
}

/** The API could not be reached: no answer at all, so no Problem Details. */
export const NETWORK_ERROR = 'network_error'

/** An answer that is not Problem Details, such as an error page from a proxy. */
export const UNKNOWN_ERROR = 'unknown_error'

/** A failed call: the HTTP status (0 without an answer) and the stable error code. */
export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly code: string,
    readonly problem: Problem | null = null,
  ) {
    super(`The API call failed with ${status} ${code}`)
    this.name = 'ApiError'
  }
}

/** The stable code of any failure: an ApiError's own, UNKNOWN_ERROR for anything else. */
export function errorCodeOf(error: unknown): string {
  return error instanceof ApiError ? error.code : UNKNOWN_ERROR
}

function isProblem(value: unknown): value is Problem {
  return typeof value === 'object' && value !== null && !Array.isArray(value)
}

/** Reads the error of a failed answer; a body that is not Problem Details gives UNKNOWN_ERROR. */
export async function readProblem(response: Response): Promise<ApiError> {
  const body: unknown = await response.json().catch(() => null)
  const problem = isProblem(body) ? body : null
  const code = typeof problem?.code === 'string' ? problem.code : UNKNOWN_ERROR
  return new ApiError(response.status, code, problem)
}
