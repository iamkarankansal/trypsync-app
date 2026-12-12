import { useState, type FormEvent } from 'react'
import { useQueryClient } from '@tanstack/react-query'
import { authApi } from '../api/endpoints'
import { useAuth } from '../auth/AuthContext'
import { titleCase } from '../lib/format'
import { Avatar, Badge, ErrorBox, Field } from '../components/ui'

export default function AccountPage() {
  const { user, email } = useAuth()
  const qc = useQueryClient()
  const [name, setName] = useState<string | null>(null)
  const [nameErr, setNameErr] = useState<unknown>(null)
  async function saveName(e: FormEvent) {
    e.preventDefault()
    if (!name?.trim()) return
    setNameErr(null)
    try {
      await authApi.updateMe(name.trim())
      await qc.invalidateQueries({ queryKey: ['me'] })
      setName(null)
    } catch (err) {
      setNameErr(err)
    }
  }
  const [f, setF] = useState({ currentPassword: '', newPassword: '', confirm: '' })
  const [error, setError] = useState<unknown>(null)
  const [ok, setOk] = useState(false)
  const [busy, setBusy] = useState(false)

  async function submit(e: FormEvent) {
    e.preventDefault()
    setOk(false)
    if (f.newPassword !== f.confirm) return setError(new Error('New passwords do not match.'))
    setBusy(true)
    setError(null)
    try {
      await authApi.changePassword({ currentPassword: f.currentPassword, newPassword: f.newPassword })
      setOk(true)
      setF({ currentPassword: '', newPassword: '', confirm: '' })
    } catch (err) {
      setError(err)
    } finally {
      setBusy(false)
    }
  }

  return (
    <>
      <div className="page-head">
        <h1>Account</h1>
      </div>
      <section className="card profile">
        <Avatar name={user?.fullName ?? email ?? '?'} size={56} />
        <div>
          {name === null ? (
            <h2>
              {user?.fullName ?? 'Signed in'}{' '}
              {user && (
                <button className="btn btn-sm btn-link" onClick={() => setName(user.fullName)}>
                  Edit name
                </button>
              )}
            </h2>
          ) : (
            <form onSubmit={saveName} className="row align-end">
              <input required maxLength={100} value={name} onChange={(e) => setName(e.target.value)} aria-label="Full name" autoFocus />
              <button className="btn btn-sm btn-primary">Save</button>
              <button type="button" className="btn btn-sm btn-ghost" onClick={() => setName(null)}>
                Cancel
              </button>
            </form>
          )}
          <ErrorBox error={nameErr} />
          <div className="muted">{email}</div>
          {user && (
            <div className="actions">
              <Badge tone={user.role === 'ADMIN' ? 'violet' : 'neutral'}>{titleCase(user.role)}</Badge>
              <Badge tone={user.status === 'ACTIVE' ? 'green' : 'red'}>{titleCase(user.status)}</Badge>
            </div>
          )}
        </div>
      </section>
      <section className="card narrow-left">
        <h2>Change password</h2>
        <form onSubmit={submit} className="stack">
          <Field label="Current password">
            <input type="password" required autoComplete="current-password" value={f.currentPassword} onChange={(e) => setF({ ...f, currentPassword: e.target.value })} />
          </Field>
          <Field label="New password" hint="8 to 72 characters">
            <input type="password" required minLength={8} maxLength={72} autoComplete="new-password" value={f.newPassword} onChange={(e) => setF({ ...f, newPassword: e.target.value })} />
          </Field>
          <Field label="Confirm new password">
            <input type="password" required minLength={8} maxLength={72} autoComplete="new-password" value={f.confirm} onChange={(e) => setF({ ...f, confirm: e.target.value })} />
          </Field>
          <ErrorBox error={error} />
          {ok && <div className="alert alert-success">Password changed.</div>}
          <button className="btn btn-primary" disabled={busy}>
            {busy ? 'Saving…' : 'Change password'}
          </button>
        </form>
      </section>
    </>
  )
}
