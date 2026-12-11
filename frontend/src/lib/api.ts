const apiBase = (import.meta.env.VITE_API_BASE_URL || '/api/v1').replace(/\/+$/, '')

export async function getApiHealth(signal: AbortSignal): Promise<string> {
  const response = await fetch(apiBase + '/health', { signal, headers: { Accept: 'application/json' } })
  if (!response.ok) throw new Error('Health check failed (' + response.status + ')')
  const body: { status?: unknown } = await response.json()
  if (body.status !== 'UP') throw new Error('The API reported an unhealthy status')
  return body.status
}
