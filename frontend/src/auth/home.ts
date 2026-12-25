import type { Role } from '../api/types'

/** Where each role lands after sign-in. Admin pages arrive in milestone 9. */
export function homeFor(role: Role): string {
  return role === 'ADMIN' ? '/admin' : '/'
}
