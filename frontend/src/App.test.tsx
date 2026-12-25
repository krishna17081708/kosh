import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import App from './App'
import { AuthProvider } from './auth/AuthContext'
import { tokenStore } from './auth/tokenStore'

function json(status: number, body: unknown): Response {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })
}

const asha = { id: 7, fullName: 'Asha Rao', email: 'asha@example.com', role: 'USER', wallet: { accountId: 3, balance: 0, status: 'ACTIVE' } }

// A tiny fake backend: only the routes these tests touch. Anything else fails loudly.
const fetchMock = vi.fn<typeof fetch>(async (input, init) => {
  const url = String(input)
  if (url === '/api/auth/login') {
    const { password } = JSON.parse(String(init?.body))
    return password === 'correct-password'
      ? json(200, { accessToken: 'token-1', tokenType: 'Bearer', expiresIn: 3600 })
      : json(401, { code: 'INVALID_CREDENTIALS', message: 'Invalid email or password', timestamp: 't' })
  }
  if (url === '/api/me') return json(200, asha)
  throw new Error(`unexpected request ${url}`)
})

function renderAt(path: string) {
  // A fresh cache per test (no retries) so tests don't share server state.
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={[path]}>
        <AuthProvider>
          <App />
        </AuthProvider>
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

beforeEach(() => {
  vi.stubGlobal('fetch', fetchMock)
  tokenStore.clear()
})
afterEach(() => {
  fetchMock.mockClear()
  vi.unstubAllGlobals()
})

describe('routing and sign-in', () => {
  it('sends a signed-out visitor to the sign-in page', async () => {
    renderAt('/send')
    expect(await screen.findByRole('heading', { name: 'Sign in' })).toBeInTheDocument()
  })

  it('shows a plain error for wrong credentials, announced as an alert', async () => {
    const user = userEvent.setup()
    renderAt('/login')
    await user.type(screen.getByLabelText('Email'), 'asha@example.com')
    await user.type(screen.getByLabelText('Password'), 'wrong-password')
    await user.click(screen.getByRole('button', { name: 'Sign in' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Email or password is incorrect.')
    expect(tokenStore.get()).toBeNull()
  })

  it('after sign-in returns the user to the page they first asked for', async () => {
    const user = userEvent.setup()
    renderAt('/send')
    await user.type(await screen.findByLabelText('Email'), 'asha@example.com')
    await user.type(screen.getByLabelText('Password'), 'correct-password')
    await user.click(screen.getByRole('button', { name: 'Sign in' }))

    expect(await screen.findByRole('heading', { name: 'Send money' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Send money' })).toHaveAttribute('aria-current', 'page')
    expect(screen.getByText('Asha Rao')).toBeInTheDocument()
  })

  it('sign-out clears the token and returns to sign-in', async () => {
    tokenStore.set('token-1')
    const user = userEvent.setup()
    renderAt('/')
    await user.click(await screen.findByRole('button', { name: 'Sign out' }))

    expect(await screen.findByRole('heading', { name: 'Sign in' })).toBeInTheDocument()
    expect(tokenStore.get()).toBeNull()
  })
})

describe('registration form', () => {
  it('checks fields before calling the server and focuses the first problem', async () => {
    const user = userEvent.setup()
    renderAt('/register')
    await user.type(await screen.findByLabelText('Email'), 'not-an-email')
    await user.click(screen.getByRole('button', { name: 'Create account' }))

    const name = screen.getByLabelText('Full name')
    expect(name).toHaveFocus()
    expect(name).toHaveAccessibleDescription('Enter your full name.')
    expect(screen.getByLabelText('Email')).toHaveAttribute('aria-invalid', 'true')
    expect(fetchMock).not.toHaveBeenCalled()
  })
})
