import { useState, useCallback, useEffect, useRef, type ReactNode } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { AuthContext } from './context'
import { ApiError, request, type Session, type Profile } from './api'

export function AuthProvider({ children }: { children: ReactNode }) {
  const cache = useQueryClient()
  const [session, setSession] = useState<Session>()
  const [passwordUpdated, setPasswordUpdated] = useState(false)
  const activeToken = useRef<string | undefined>(undefined)
  const logout = useCallback(() => { activeToken.current = undefined; setSession(undefined); cache.clear() }, [cache])
  const profile = useQuery({
    queryKey: ['profile', session?.user.id], enabled: !!session, retry: false,
    queryFn: async () => {
      const token = session?.accessToken
      try { return await request<Profile>('/me', 'GET', undefined, token) }
      catch (error) {
        if (activeToken.current === token && error instanceof ApiError && [401, 403].includes(error.status)) logout()
        throw error
      }
    },
    refetchInterval: 30_000,
  })
  useEffect(() => {
    if (!session) return
    const timeout = setTimeout(logout, Math.max(0, Date.parse(session.expiresAt) - Date.now()))
    return () => clearTimeout(timeout)
  }, [session, logout])
  function begin(next: Session) {
    cache.clear()
    cache.setQueryData(['profile', next.user.id], next.user)
    activeToken.current = next.accessToken
    setPasswordUpdated(false)
    setSession(next)
  }
  return <AuthContext.Provider value={{ user: session && profile.data, token: session?.accessToken,
    loading: !!session && profile.isPending, failed: !!session && profile.isError,
    passwordUpdated, finishPasswordUpdate: () => { setPasswordUpdated(true); logout() },
    begin, logout, refresh: () => void profile.refetch() }}>{children}</AuthContext.Provider>
}
