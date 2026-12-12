import { useState, type FormEvent } from 'react'
import { Link, Navigate, useLocation, useNavigate } from 'react-router-dom'
import { useAuth } from '../auth/AuthContext'
import { ApiError } from '../api/client'
import { ErrorBox, Field } from '../components/ui'
import AuthShell from './AuthShell'

export default function LoginPage() {
  const { login, token, sessionMessage } = useAuth()
  const nav = useNavigate()
  const loc = useLocation()
  const from = (loc.state as { from?: string; registered?: string } | null)?.from ?? '/trips'
  const registered = (loc.state as { registered?: string } | null)?.registered
  const [email, setEmail] = useState(registered ?? '')
  const [password, setPassword] = useState('')
  const [error, setError] = useState<unknown>(null)
  const [busy, setBusy] = useState(false)

  if (token) return <Navigate to={from} replace />

  async function submit(e: FormEvent) {
    e.preventDefault()
    setBusy(true)
    setError(null)
    try {
      await login(email.trim(), password)
      nav(from, { replace: true })
    } catch (err) {
      setError(
        err instanceof ApiError && err.status === 401
          ? new Error('Invalid email or password, or the account is disabled.')
          : err,
      )
    } finally {
      setBusy(false)
    }
  }

  return (
    <AuthShell title="Welcome back" subtitle="Sign in to your trips.">
      {sessionMessage && <div className="alert alert-info">{sessionMessage}</div>}
      {registered && <div className="alert alert-success">Account created. Sign in to continue.</div>}
      <form onSubmit={submit} className="stack">
        <Field label="Email">
          <input type="email" required autoComplete="email" value={email} onChange={(e) => setEmail(e.target.value)} />
        </Field>
        <Field label="Password">
          <input type="password" required autoComplete="current-password" value={password} onChange={(e) => setPassword(e.target.value)} />
        </Field>
        <ErrorBox error={error} />
        <button className="btn btn-primary btn-block" disabled={busy}>
          {busy ? 'Signing in…' : 'Sign in'}
        </button>
      </form>
      <p className="muted center">
        New here? <Link to="/register" state={{ from }}>Create an account</Link>
      </p>
    </AuthShell>
  )
}
