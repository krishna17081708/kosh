import { useRef, useState, type FormEvent } from 'react'
import { Link, useLocation, useNavigate } from 'react-router'
import { ApiError } from '../api/errors'
import { useAuth } from '../auth/AuthContext'
import { Alert } from '../ui/Alert'
import { Button } from '../ui/Button'
import { TextField } from '../ui/TextField'
import { AuthLayout } from './AuthLayout'

/** Messages keyed by the backend's stable error codes, in Kosh's calm, plain voice. */
function signInMessage(error: unknown): string {
  if (error instanceof ApiError) {
    if (error.code === 'INVALID_CREDENTIALS') return 'Email or password is incorrect.'
    if (error.code === 'TOO_MANY_ATTEMPTS') return 'Too many failed attempts. Wait 15 minutes, then try again.'
    return error.message
  }
  return 'Something went wrong. Please try again.'
}

export function LoginPage() {
  const { signIn } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const emailRef = useRef<HTMLInputElement>(null)

  const from = (location.state as { from?: string } | null)?.from

  async function onSubmit(event: FormEvent) {
    event.preventDefault()
    if (!email.trim() || !password) {
      setError('Enter your email and password.')
      emailRef.current?.focus()
      return
    }
    setSubmitting(true)
    setError(null)
    try {
      await signIn(email, password)
      // The guards send each role to its home; a remembered page wins if there is one.
      navigate(from ?? '/', { replace: true })
    } catch (e) {
      setError(signInMessage(e))
      setSubmitting(false)
    }
  }

  return (
    <AuthLayout
      title="Sign in"
      footer={
        <>
          New to Kosh?{' '}
          <Link to="/register" className="font-medium text-accent underline underline-offset-2 hover:text-accent-hover">
            Create an account
          </Link>
        </>
      }
    >
      <form onSubmit={onSubmit} noValidate className="space-y-4">
        {error && <Alert>{error}</Alert>}
        <TextField
          ref={emailRef}
          label="Email"
          type="email"
          autoComplete="email"
          value={email}
          onChange={(e) => setEmail(e.target.value)}
        />
        <TextField
          label="Password"
          type="password"
          autoComplete="current-password"
          value={password}
          onChange={(e) => setPassword(e.target.value)}
        />
        <Button type="submit" loading={submitting} loadingText="Signing in…" className="w-full">
          Sign in
        </Button>
      </form>
    </AuthLayout>
  )
}
