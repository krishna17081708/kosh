import { useQuery, useQueryClient } from '@tanstack/react-query'
import { createContext, useContext, useEffect, useState, type ReactNode } from 'react'
import { getMe, login as apiLogin, logout as apiLogout } from '../api/endpoints'
import { queryKeys } from '../api/queryClient'
import type { MeResponse } from '../api/types'
import { tokenStore } from './tokenStore'

type AuthState =
  | { status: 'signed-out' }
  | { status: 'loading' } // a token exists; /api/me hasn't answered yet
  | { status: 'signed-in'; me: MeResponse }

interface AuthContextValue {
  auth: AuthState
  signIn: (email: string, password: string) => Promise<void>
  signOut: () => void
}

const AuthContext = createContext<AuthContextValue | null>(null)

/**
 * Who is signed in, for the whole app. The token is the source of truth (tokenStore); the profile and role come from
 * GET /api/me, never from decoding the JWT in the browser: the server decides, the UI only reflects it.
 */
export function AuthProvider({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient()
  const [token, setToken] = useState(() => tokenStore.get())

  // Any sign-out (button, or a 401 anywhere in client.ts) arrives here.
  useEffect(
    () =>
      tokenStore.subscribe((next) => {
        setToken(next)
        // Drop the previous user's cached balance and history, so the next user can never see them.
        if (next === null) queryClient.clear()
      }),
    [queryClient],
  )

  const me = useQuery({
    queryKey: queryKeys.me,
    queryFn: ({ signal }) => getMe(signal),
    enabled: token !== null,
  })

  let auth: AuthState
  if (token === null) auth = { status: 'signed-out' }
  else if (me.data) auth = { status: 'signed-in', me: me.data }
  else if (me.isError) auth = { status: 'signed-out' } // e.g. the account no longer exists
  else auth = { status: 'loading' }

  const value: AuthContextValue = {
    auth,
    signIn: async (email, password) => {
      await apiLogin(email, password) // stores the token → subscriber above → /api/me loads
    },
    signOut: apiLogout,
  }
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

// The hook lives with its provider. Cost: Fast Refresh reloads this file instead of hot-swapping it, which is fine
// for a file that rarely changes.
// oxlint-disable-next-line react/only-export-components
export function useAuth(): AuthContextValue {
  const value = useContext(AuthContext)
  if (!value) throw new Error('useAuth must be used inside <AuthProvider>')
  return value
}
