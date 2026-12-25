import { NavLink, Outlet } from 'react-router'
import { useAuth } from '../auth/AuthContext'
import { Button } from '../ui/Button'

export interface ShellLink {
  to: string
  label: string
  end: boolean
}

const userLinks: ShellLink[] = [
  { to: '/', label: 'Dashboard', end: true },
  { to: '/send', label: 'Send money', end: false },
  { to: '/add-money', label: 'Add money', end: false },
  { to: '/history', label: 'History', end: false },
]

/**
 * The frame around every signed-in user page. NavLink sets aria-current="page" on the active link, so screen
 * readers announce where you are; the visual style reads the same attribute, so the two can't drift apart.
 */
export function AppShell({ links = userLinks, area }: { links?: ShellLink[]; area?: string }) {
  const { auth, signOut } = useAuth()
  const name = auth.status === 'signed-in' ? auth.me.fullName : ''

  return (
    <div className="min-h-screen">
      <a
        href="#main"
        className="sr-only focus:not-sr-only focus:absolute focus:top-2 focus:left-2 focus:z-10 focus:rounded-control
          focus:bg-surface focus:px-3 focus:py-2 focus:shadow-card"
      >
        Skip to content
      </a>
      <header className="bg-surface shadow-card">
        <div className="mx-auto flex max-w-5xl flex-wrap items-center gap-x-8 gap-y-2 px-4 py-3">
          <span className="text-lg font-semibold tracking-tight text-accent">
            Kosh{area && <span className="ml-2 text-sm font-medium text-muted">{area}</span>}
          </span>
          <nav aria-label="Main" className="order-last w-full md:order-none md:w-auto">
            <ul className="flex flex-wrap gap-1">
              {links.map((l) => (
                <li key={l.to}>
                  <NavLink
                    to={l.to}
                    end={l.end}
                    className="block rounded-control px-3 py-2 text-sm font-medium text-muted hover:text-ink
                      aria-[current=page]:bg-accent-tint aria-[current=page]:text-accent"
                  >
                    {l.label}
                  </NavLink>
                </li>
              ))}
            </ul>
          </nav>
          <div className="ml-auto flex items-center gap-3">
            <span className="text-sm text-muted">{name}</span>
            <Button variant="secondary" onClick={signOut}>
              Sign out
            </Button>
          </div>
        </div>
      </header>
      <main id="main" tabIndex={-1} className="mx-auto max-w-5xl px-4 py-8">
        <Outlet />
      </main>
    </div>
  )
}
