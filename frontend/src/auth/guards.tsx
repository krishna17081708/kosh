import type { ReactNode } from 'react'
import { Navigate, useLocation } from 'react-router'
import type { Role } from '../api/types'
import { useAuth } from './AuthContext'
import { homeFor } from './home'

/**
 * Route guards decide what the UI SHOWS. They are not security: the backend checks every request (JWT + role).
 * Hiding a page from the wrong role only avoids showing screens whose requests would fail with 401/403 anyway.
 */
export function RequireRole({ role, children }: { role: Role; children: ReactNode }) {
  const { auth } = useAuth()
  const location = useLocation()

  if (auth.status === 'loading') return <FullPageStatus text="Loading your account…" />
  if (auth.status === 'signed-out') {
    // Remember where the user was going, so sign-in can return them there.
    return <Navigate to="/login" replace state={{ from: location.pathname }} />
  }
  if (auth.me.role !== role) return <Navigate to={homeFor(auth.me.role)} replace />
  return children
}

/** Login and register: a signed-in user has nothing to do there. */
export function RequireSignedOut({ children }: { children: ReactNode }) {
  const { auth } = useAuth()
  if (auth.status === 'loading') return <FullPageStatus text="Loading your account…" />
  if (auth.status === 'signed-in') return <Navigate to={homeFor(auth.me.role)} replace />
  return children
}

function FullPageStatus({ text }: { text: string }) {
  return (
    <p role="status" className="p-8 text-center text-muted">
      {text}
    </p>
  )
}
