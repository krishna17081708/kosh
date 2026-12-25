/**
 * Where the JWT lives in the browser: sessionStorage (decided in milestone 8, see docs/learning/progress.md).
 * Survives a page refresh, cleared when the tab closes, not shared between tabs. Readable by any script on the page,
 * like localStorage, so the real defence is not having XSS (React escapes output; no dangerouslySetInnerHTML).
 *
 * Every storage call is wrapped: storage can throw (privacy modes, disabled site data), and the app must still work
 * for the current page even if it can't remember the token.
 */
const KEY = 'kosh.token'

type Listener = (token: string | null) => void
const listeners = new Set<Listener>()
let memoryCopy: string | null = null

function read(): string | null {
  try {
    return sessionStorage.getItem(KEY)
  } catch {
    return memoryCopy
  }
}

export const tokenStore = {
  get(): string | null {
    return read() ?? memoryCopy
  },

  set(token: string): void {
    memoryCopy = token
    try {
      sessionStorage.setItem(KEY, token)
    } catch {
      // keep the in-memory copy only
    }
    listeners.forEach((l) => l(token))
  },

  clear(): void {
    memoryCopy = null
    try {
      sessionStorage.removeItem(KEY)
    } catch {
      // nothing stored
    }
    listeners.forEach((l) => l(null))
  },

  /** The auth context (step 4) subscribes, so a 401 anywhere signs the whole app out. Returns an unsubscribe. */
  subscribe(listener: Listener): () => void {
    listeners.add(listener)
    return () => listeners.delete(listener)
  },
}
