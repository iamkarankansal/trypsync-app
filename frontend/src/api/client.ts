import type { ApiErrorResponse } from './types'

// Empty base = same origin (Vite proxy in dev). Set VITE_API_BASE_URL to call the API directly.
const BASE_URL = (import.meta.env.VITE_API_BASE_URL as string | undefined)?.replace(/\/$/, '') ?? ''

const TOKEN_KEY = 'tripsync.token'

export const tokenStore = {
  get: () => localStorage.getItem(TOKEN_KEY),
  set: (t: string) => localStorage.setItem(TOKEN_KEY, t),
  clear: () => localStorage.removeItem(TOKEN_KEY),
}

let onUnauthorized: (() => void) | null = null
export function setUnauthorizedHandler(fn: (() => void) | null) {
  onUnauthorized = fn
}

export class ApiError extends Error {
  status: number
  validationErrors?: Record<string, string> | null
  constructor(status: number, message: string, validationErrors?: Record<string, string> | null) {
    super(message)
    this.status = status
    this.validationErrors = validationErrors
  }
}

type Body = BodyInit | object | undefined

async function parseError(res: Response): Promise<ApiError> {
  const text = await res.text().catch(() => '')
  let message = text || res.statusText || `Request failed (${res.status})`
  let validationErrors: Record<string, string> | null | undefined
  try {
    const data = JSON.parse(text) as ApiErrorResponse
    if (data && typeof data === 'object') {
      message = data.message || data.error || message
      validationErrors = data.validationErrors
    }
  } catch {
    // plain-text body (e.g. old login 401)
  }
  if (res.status === 403 && !text) message = "You don't have permission to do that."
  return new ApiError(res.status, message, validationErrors)
}

export async function request<T = void>(
  method: string,
  path: string,
  body?: Body,
  opts: { raw?: boolean; auth?: boolean } = {},
): Promise<T> {
  const headers: Record<string, string> = {}
  const token = tokenStore.get()
  if (token && opts.auth !== false) headers.Authorization = `Bearer ${token}`

  let payload: BodyInit | undefined
  if (body instanceof FormData || body instanceof Blob) {
    payload = body
  } else if (body !== undefined) {
    headers['Content-Type'] = 'application/json'
    payload = JSON.stringify(body)
  }

  const res = await fetch(BASE_URL + path, { method, headers, body: payload })

  if (!res.ok) {
    const err = await parseError(res)
    // 401 = missing/expired token. Don't treat a failed login as a session expiry.
    if (res.status === 401 && token && opts.auth !== false) onUnauthorized?.()
    throw err
  }
  if (opts.raw) return res as unknown as T
  if (res.status === 204) return undefined as T
  const text = await res.text()
  return (text ? JSON.parse(text) : undefined) as T
}

export const http = {
  get: <T>(p: string) => request<T>('GET', p),
  post: <T = void>(p: string, b?: Body) => request<T>('POST', p, b),
  put: <T = void>(p: string, b?: Body) => request<T>('PUT', p, b),
  patch: <T = void>(p: string, b?: Body) => request<T>('PATCH', p, b),
  del: (p: string) => request<void>('DELETE', p),
}
