import { useState } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import { useQueryClient } from '@tanstack/react-query'
import { invitationsApi } from '../api/endpoints'
import type { InvitationResponse } from '../api/types'
import { titleCase } from '../lib/format'
import { ErrorBox } from '../components/ui'
import { useAuth } from '../auth/AuthContext'

export default function AcceptInvitationPage() {
  const [params] = useSearchParams()
  const token = params.get('token') ?? ''
  const { email } = useAuth()
  const qc = useQueryClient()
  const nav = useNavigate()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<unknown>(null)
  const [done, setDone] = useState<InvitationResponse | null>(null)

  async function respond(accept: boolean) {
    setBusy(true)
    setError(null)
    try {
      const res = accept ? await invitationsApi.acceptByToken(token) : await invitationsApi.rejectByToken(token)
      await Promise.all([
        qc.invalidateQueries({ queryKey: ['trips'] }),
        qc.invalidateQueries({ queryKey: ['my-invitations'] }),
        qc.invalidateQueries({ queryKey: ['notifications'] }),
      ])
      if (accept) nav(`/trips/${res.tripId}`, { replace: true })
      else setDone(res)
    } catch (e) {
      setError(e)
    } finally {
      setBusy(false)
    }
  }

  if (!token) {
    return (
      <div className="card narrow">
        <h1>Invitation link incomplete</h1>
        <p className="muted">The link is missing its token. Open it again from your email.</p>
        <Link to="/invitations">Go to invitations</Link>
      </div>
    )
  }

  return (
    <div className="card narrow center">
      <div className="big-emoji">✉️</div>
      <h1>You've been invited to a trip</h1>
      {done ? (
        <>
          <p>Invitation {titleCase(done.status)}.</p>
          <Link to="/trips" className="btn btn-ghost">
            Back to trips
          </Link>
        </>
      ) : (
        <>
          <p className="muted">
            You're signed in as <strong>{email}</strong>. The invitation must be for this email address.
          </p>
          <ErrorBox error={error} />
          <div className="actions center">
            <button className="btn btn-ghost" disabled={busy} onClick={() => respond(false)}>
              Decline
            </button>
            <button className="btn btn-primary" disabled={busy} onClick={() => respond(true)}>
              {busy ? 'Working…' : 'Accept and join'}
            </button>
          </div>
        </>
      )}
    </div>
  )
}
