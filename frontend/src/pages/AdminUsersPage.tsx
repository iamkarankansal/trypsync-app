import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { adminApi } from '../api/endpoints'
import type { UserResponse } from '../api/types'
import { titleCase } from '../lib/format'
import { Avatar, Badge, ConfirmButton, ErrorBox, Field, Modal, Spinner, errorMessage } from '../components/ui'
import { useAuth } from '../auth/AuthContext'

function EditUser({ u, onClose }: { u: UserResponse; onClose: () => void }) {
  const qc = useQueryClient()
  const [f, setF] = useState({ fullName: u.fullName, email: u.email, newPassword: '' })
  const [error, setError] = useState<unknown>(null)
  const [busy, setBusy] = useState(false)
  async function save() {
    setBusy(true)
    setError(null)
    try {
      if (f.fullName !== u.fullName || f.email !== u.email) await adminApi.updateUser(u.id, { fullName: f.fullName, email: f.email })
      if (f.newPassword) await adminApi.resetPassword(u.id, f.newPassword)
      await qc.invalidateQueries({ queryKey: ['admin-users'] })
      onClose()
    } catch (e) {
      setError(e)
      setBusy(false)
    }
  }
  return (
    <Modal title={`Edit ${u.fullName}`} onClose={onClose}>
      <div className="stack">
        <Field label="Full name">
          <input value={f.fullName} maxLength={100} onChange={(e) => setF({ ...f, fullName: e.target.value })} />
        </Field>
        <Field label="Email">
          <input type="email" value={f.email} maxLength={150} onChange={(e) => setF({ ...f, email: e.target.value })} />
        </Field>
        <Field label="Reset password" hint="Leave empty to keep the current password. 8 to 72 characters.">
          <input type="password" minLength={8} maxLength={72} value={f.newPassword} onChange={(e) => setF({ ...f, newPassword: e.target.value })} />
        </Field>
        <ErrorBox error={error} />
        <button className="btn btn-primary" disabled={busy || (!!f.newPassword && f.newPassword.length < 8)} onClick={save}>
          {busy ? 'Saving…' : 'Save'}
        </button>
      </div>
    </Modal>
  )
}

export default function AdminUsersPage() {
  const { user: me } = useAuth()
  const qc = useQueryClient()
  const users = useQuery({ queryKey: ['admin-users'], queryFn: adminApi.users })
  const [editing, setEditing] = useState<UserResponse | null>(null)
  const [search, setSearch] = useState('')
  const refresh = () => qc.invalidateQueries({ queryKey: ['admin-users'] })
  const status = useMutation({ mutationFn: (u: UserResponse) => adminApi.setStatus(u.id, u.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE'), onSuccess: refresh })
  const remove = useMutation({ mutationFn: (id: number) => adminApi.remove(id), onSuccess: refresh })

  const list = (users.data ?? []).filter((u) => `${u.fullName} ${u.email}`.toLowerCase().includes(search.toLowerCase()))

  return (
    <>
      <div className="page-head">
        <div>
          <h1>Users</h1>
          <p className="muted">Admin only. {users.data ? `${users.data.length} accounts.` : ''}</p>
        </div>
        <input className="search" placeholder="Search name or email" value={search} onChange={(e) => setSearch(e.target.value)} />
      </div>
      {(status.error || remove.error) && <div className="alert alert-error">{errorMessage(status.error || remove.error)}</div>}
      {users.isLoading ? (
        <Spinner />
      ) : users.error ? (
        <ErrorBox error={users.error} />
      ) : (
        <div className="card table-wrap">
          <table className="table">
            <thead>
              <tr>
                <th>User</th>
                <th>Role</th>
                <th>Status</th>
                <th />
              </tr>
            </thead>
            <tbody>
              {list.map((u) => (
                <tr key={u.id}>
                  <td>
                    <div className="person">
                      <Avatar name={u.fullName} />
                      <div>
                        <div className="strong">{u.fullName}</div>
                        <div className="muted small">{u.email}</div>
                      </div>
                    </div>
                  </td>
                  <td>
                    <Badge tone={u.role === 'ADMIN' ? 'violet' : 'neutral'}>{titleCase(u.role)}</Badge>
                  </td>
                  <td>
                    <Badge tone={u.status === 'ACTIVE' ? 'green' : 'red'}>{titleCase(u.status)}</Badge>
                  </td>
                  <td className="actions right">
                    <button className="btn btn-sm btn-ghost" onClick={() => setEditing(u)}>
                      Edit
                    </button>
                    {u.id !== me?.id && (
                      <>
                        <button className="btn btn-sm btn-ghost" onClick={() => status.mutate(u)}>
                          {u.status === 'ACTIVE' ? 'Disable' : 'Enable'}
                        </button>
                        <ConfirmButton message={`Delete ${u.fullName}? This cannot be undone.`} onConfirm={() => remove.mutate(u.id)}>
                          Delete
                        </ConfirmButton>
                      </>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {editing && <EditUser u={editing} onClose={() => setEditing(null)} />}
    </>
  )
}
