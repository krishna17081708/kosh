import { useAuth } from '../auth/AuthContext'
import { Button } from '../ui/Button'

/** Admins have no wallet (D15). Their pages are milestone 9; until then they can at least sign out. */
export function AdminPlaceholder() {
  const { signOut } = useAuth()
  return (
    <main className="mx-auto max-w-3xl px-4 py-12">
      <h1 className="text-2xl font-semibold text-ink">Kosh admin</h1>
      <p className="mt-2 text-muted">Admin pages arrive in milestone 9.</p>
      <Button variant="secondary" className="mt-6" onClick={signOut}>
        Sign out
      </Button>
    </main>
  )
}
