export type Role = 'CUSTOMER' | 'VENDOR' | 'ADMIN'
export type Profile = { id: string; displayName: string; email: string; roles: Role[]; vendorApplicationStatus: string | null }
export type Session = { accessToken: string; expiresAt: string; user: Profile }
export type Application = { id: string; businessName: string; city: string; approvalStatus: string }
export class ApiError extends Error {
  constructor(readonly status: number, message: string) { super(message) }
}
const base = (import.meta.env.VITE_API_BASE_URL || '/api/v1').replace(/\/+$/, '')
export async function request<T>(path: string, method = 'GET', body?: object, token?: string, headers?: Record<string,string>): Promise<T> {
  const response = await fetch(base + path, {
    method, cache: 'no-store', credentials: 'omit',
    headers: { ...headers, Accept: 'application/json', ...(body && { 'Content-Type': 'application/json' }), ...(token && { Authorization: 'Bearer ' + token }) },
    body: body && JSON.stringify(body),
  })
  if (!response.ok) {
    const issue = await response.json().catch(() => ({}))
    throw new ApiError(response.status, issue.detail || 'Request failed. Please try again.')
  }
  if (response.status === 204 || response.headers.get('content-length') === '0') return undefined as T
  return response.json()
}
export function home(user: Profile) {
  if (user.roles.includes('ADMIN')) return '/admin'
  if (user.roles.includes('VENDOR')) return '/vendor'
  if (user.vendorApplicationStatus === 'PENDING') return '/vendor/pending'
  return '/customer'
}
