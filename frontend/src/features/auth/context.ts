import { createContext, useContext } from 'react'
import type { Profile, Session } from './api'

export const AuthContext = createContext<{
  user?: Profile; token?: string; loading: boolean; failed: boolean
  passwordUpdated: boolean; finishPasswordUpdate: () => void
  begin: (session: Session) => void; logout: () => void; refresh: () => void
} | null>(null)
export function useAuth() {
  const auth = useContext(AuthContext)
  if (!auth) throw new Error('Missing authentication provider')
  return auth
}
