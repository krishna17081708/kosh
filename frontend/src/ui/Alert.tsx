import type { ReactNode } from 'react'

/**
 * A message about the whole form or page. role="alert" makes screen readers announce it the moment it appears,
 * so a failed sign-in is heard, not only seen. The tone is carried by words and colour together.
 */
export function Alert({ tone = 'error', children }: { tone?: 'error' | 'info'; children: ReactNode }) {
  const toneClass = tone === 'error' ? 'bg-danger-tint text-danger' : 'bg-accent-tint text-ink'
  return (
    <div role={tone === 'error' ? 'alert' : 'status'} className={`rounded-control px-3 py-2.5 text-sm ${toneClass}`}>
      {children}
    </div>
  )
}
