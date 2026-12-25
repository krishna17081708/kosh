import { useRef, useState, type FormEvent } from 'react'
import { Link, useNavigate } from 'react-router'
import { register } from '../api/endpoints'
import { ApiError } from '../api/errors'
import { useAuth } from '../auth/AuthContext'
import { Alert } from '../ui/Alert'
import { Button } from '../ui/Button'
import { TextField } from '../ui/TextField'
import { AuthLayout } from './AuthLayout'

type Field = 'fullName' | 'email' | 'password'
type Errors = Partial<Record<Field, string>>

/**
 * The same rules as RegisterRequest on the server, checked here only to answer faster and more kindly.
 * The server checks again; the browser is never trusted.
 */
function validate(fullName: string, email: string, password: string): Errors {
  const errors: Errors = {}
  if (!fullName.trim()) errors.fullName = 'Enter your full name.'
  else if (fullName.trim().length > 100) errors.fullName = 'Use at most 100 characters.'
  if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email.trim())) errors.email = 'Enter an email address like name@example.com.'
  const bytes = new TextEncoder().encode(password).length // BCrypt counts bytes, not characters
  if (password.length < 8) errors.password = 'Use at least 8 characters.'
  else if (bytes > 72) errors.password = 'This password is too long. Use at most 72 bytes (fewer for accented letters).'
  return errors
}

export function RegisterPage() {
  const { signIn } = useAuth()
  const navigate = useNavigate()
  const [fullName, setFullName] = useState('')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [errors, setErrors] = useState<Errors>({})
  const [formError, setFormError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)
  const refs = {
    fullName: useRef<HTMLInputElement>(null),
    email: useRef<HTMLInputElement>(null),
    password: useRef<HTMLInputElement>(null),
  }

  async function onSubmit(event: FormEvent) {
    event.preventDefault()
    setFormError(null)
    const found = validate(fullName, email, password)
    setErrors(found)
    const first = (['fullName', 'email', 'password'] as const).find((f) => found[f])
    if (first) {
      refs[first].current?.focus() // move keyboard and screen-reader users straight to the problem
      return
    }
    setSubmitting(true)
    try {
      await register(fullName.trim(), email.trim(), password)
      await signIn(email.trim(), password) // registration doesn't return a token; sign in with the same details
      navigate('/', { replace: true })
    } catch (e) {
      setSubmitting(false)
      if (e instanceof ApiError && e.code === 'EMAIL_TAKEN') {
        setErrors({ email: 'An account with this email already exists. Sign in instead.' })
        refs.email.current?.focus()
      } else {
        setFormError(e instanceof ApiError ? e.message : 'Something went wrong. Please try again.')
      }
    }
  }

  return (
    <AuthLayout
      title="Create your Kosh account"
      footer={
        <>
          Already have an account?{' '}
          <Link to="/login" className="font-medium text-accent underline underline-offset-2 hover:text-accent-hover">
            Sign in
          </Link>
        </>
      }
    >
      <form onSubmit={onSubmit} noValidate className="space-y-4">
        {formError && <Alert>{formError}</Alert>}
        <TextField
          ref={refs.fullName}
          label="Full name"
          autoComplete="name"
          value={fullName}
          error={errors.fullName}
          onChange={(e) => setFullName(e.target.value)}
        />
        <TextField
          ref={refs.email}
          label="Email"
          type="email"
          autoComplete="email"
          value={email}
          error={errors.email}
          onChange={(e) => setEmail(e.target.value)}
        />
        <TextField
          ref={refs.password}
          label="Password"
          type="password"
          autoComplete="new-password"
          hint="At least 8 characters."
          value={password}
          error={errors.password}
          onChange={(e) => setPassword(e.target.value)}
        />
        <Button type="submit" loading={submitting} loadingText="Creating account…" className="w-full">
          Create account
        </Button>
      </form>
    </AuthLayout>
  )
}
