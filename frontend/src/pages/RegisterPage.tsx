import { useState, type FormEvent } from 'react'
import { Link, Navigate, useLocation, useNavigate } from 'react-router-dom'
import { useAuth } from '../auth/AuthContext'
import { authApi } from '../api/endpoints'
import { ErrorBox, Field } from '../components/ui'
import AuthShell from './AuthShell'

export default function RegisterPage() {
  const { token, login } = useAuth()
  const nav = useNavigate()
  const from = (useLocation().state as { from?: string } | null)?.from ?? '/trips'
  const [form, setForm] = useState({ fullName: '', email: '', password: '', confirm: '' })
  const [error, setError] = useState<unknown>(null)
  const [busy, setBusy] = useState(false)

  if (token) return <Navigate to="/trips" replace />
  const set = (k: keyof typeof form) => (e: React.ChangeEvent<HTMLInputElement>) => setForm({ ...form, [k]: e.target.value })

  async function submit(e: FormEvent) {
    e.preventDefault()
    if (form.password !== form.confirm) return setError(new Error('Passwords do not match.'))
    setBusy(true)
    setError(null)
    try {
      await authApi.register({ fullName: form.fullName.trim(), email: form.email.trim(), password: form.password })
      try {
        await login(form.email.trim(), form.password)
        nav(from, { replace: true })
      } catch {
        nav('/login', { state: { registered: form.email.trim(), from } })
      }
    } catch (err) {
      setError(err)
    } finally {
      setBusy(false)
    }
  }

  return (
    <AuthShell title="Create your account" subtitle="It takes less than a minute.">
      <form onSubmit={submit} className="stack">
        <Field label="Full name">
          <input required maxLength={100} autoComplete="name" value={form.fullName} onChange={set('fullName')} />
        </Field>
        <Field label="Email">
          <input type="email" required maxLength={150} autoComplete="email" value={form.email} onChange={set('email')} />
        </Field>
        <Field label="Password" hint="8 to 72 characters">
          <input type="password" required minLength={8} maxLength={72} autoComplete="new-password" value={form.password} onChange={set('password')} />
        </Field>
        <Field label="Confirm password">
          <input type="password" required minLength={8} maxLength={72} autoComplete="new-password" value={form.confirm} onChange={set('confirm')} />
        </Field>
        <ErrorBox error={error} />
        <button className="btn btn-primary btn-block" disabled={busy}>
          {busy ? 'Creating…' : 'Create account'}
        </button>
      </form>
      <p className="muted center">
        Already have an account? <Link to="/login" state={{ from }}>Sign in</Link>
      </p>
    </AuthShell>
  )
}
