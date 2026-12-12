import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { setUnauthorizedHandler, tokenStore } from '../api/client'
import { authApi } from '../api/endpoints'
import type { UserResponse } from '../api/types'
import { decodeJwt, isExpired } from './jwt'

interface AuthState {
  token: string | null
  email: string | null
  user: UserResponse | null // from /api/users/me (null if the endpoint is unavailable)
  isAdmin: boolean
  login: (email: string, password: string) => Promise<void>
  logout: (reason?: string) => void
  sessionMessage: string | null
}

const AuthContext = createContext<AuthState | null>(null)

function initialToken() {
  const t = tokenStore.get()
  if (t && isExpired(t)) {
    tokenStore.clear()
    return null
  }
  return t
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const [token, setToken] = useState<string | null>(initialToken)
  const [sessionMessage, setSessionMessage] = useState<string | null>(null)
  const qc = useQueryClient()

  const logout = useCallback(
    (reason?: string) => {
      tokenStore.clear()
      setToken(null)
      setSessionMessage(reason ?? null)
      qc.clear()
    },
    [qc],
  )

  useEffect(() => {
    setUnauthorizedHandler(() => logout('Your session expired. Please sign in again.'))
    return () => setUnauthorizedHandler(null)
  }, [logout])

  // Log out when the JWT expires (backend default: 1 hour).
  useEffect(() => {
    if (!token) return
    const exp = decodeJwt(token)?.exp
    if (!exp) return
    const ms = exp * 1000 - Date.now()
    const id = setTimeout(() => logout('Your session expired. Please sign in again.'), Math.max(ms, 0))
    return () => clearTimeout(id)
  }, [token, logout])

  const me = useQuery({
    queryKey: ['me', token],
    queryFn: authApi.me,
    enabled: !!token,
    retry: false,
    staleTime: 5 * 60_000,
  })

  const login = useCallback(async (email: string, password: string) => {
    const res = await authApi.login({ email, password })
    tokenStore.set(res.accessToken)
    setSessionMessage(null)
    setToken(res.accessToken)
  }, [])

  const value = useMemo<AuthState>(() => {
    const user = me.data ?? null
    return {
      token,
      email: user?.email ?? (token ? decodeJwt(token)?.sub ?? null : null),
      user,
      isAdmin: user?.role === 'ADMIN',
      login,
      logout,
      sessionMessage,
    }
  }, [token, me.data, login, logout, sessionMessage])

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

// eslint-disable-next-line react-refresh/only-export-components
export function useAuth() {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('useAuth must be used inside AuthProvider')
  return ctx
}
