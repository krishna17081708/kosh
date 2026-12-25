import type { ReactNode } from 'react'

/** Shared frame for sign-in and registration: the product name, one heading, one card. */
export function AuthLayout({ title, children, footer }: { title: string; children: ReactNode; footer: ReactNode }) {
  return (
    <main className="flex min-h-screen flex-col items-center px-4 pt-16 pb-12 sm:pt-24">
      <p className="text-xl font-semibold tracking-tight text-accent">Kosh</p>
      <title>{`${title} · Kosh`}</title>
      <h1 className="mt-6 text-2xl font-semibold text-ink">{title}</h1>
      <div className="mt-6 w-full max-w-sm rounded-card bg-surface p-6 shadow-card">{children}</div>
      <div className="mt-6 text-sm text-muted">{footer}</div>
    </main>
  )
}
