import { useState, type FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { invitationsApi, tripsApi } from '../../api/endpoints'
import type { TripMemberRole } from '../../api/types'
import { dateTime, shortDate, titleCase } from '../../lib/format'
import { Avatar, Badge, ConfirmButton, ErrorBox, Field, errorMessage } from '../../components/ui'
import { useTrip } from './TripContext'

const roleHelp: Record<TripMemberRole, string> = {
  OWNER: 'Full control, including members and deleting the trip',
  EDITOR: 'Can edit the itinerary and add expenses',
  VIEWER: 'Can view everything and add expenses',
}

function InviteForm() {
  const { trip } = useTrip()
  const [email, setEmail] = useState('')
  const [role, setRole] = useState<TripMemberRole>('EDITOR')
  const [sent, setSent] = useState<string | null>(null)
  const qc = useQueryClient()
  const [emailFailed, setEmailFailed] = useState(false)
  const invite = useMutation({
    mutationFn: () => invitationsApi.invite(trip.id, { email: email.trim(), role }),
    onSuccess: (r) => {
      setSent(r.inviteeEmail)
      setEmailFailed(r.emailSent === false)
      setEmail('')
      qc.invalidateQueries({ queryKey: ['trip-invitations', trip.id] })
    },
  })
  function submit(e: FormEvent) {
    e.preventDefault()
    setSent(null)
    invite.mutate()
  }
  return (
    <section className="card">
      <h2>Invite someone</h2>
      <p className="muted small">They get an email with a link that is valid for 48 hours. They need a TripSync account with the same email.</p>
      <form onSubmit={submit} className="row align-end">
        <Field label="Email">
          <input type="email" required maxLength={150} value={email} onChange={(e) => setEmail(e.target.value)} placeholder="friend@example.com" />
        </Field>
        <Field label="Role">
          <select value={role} onChange={(e) => setRole(e.target.value as TripMemberRole)}>
            <option value="EDITOR">Editor</option>
            <option value="VIEWER">Viewer</option>
          </select>
        </Field>
        <button className="btn btn-primary" disabled={invite.isPending}>
          {invite.isPending ? 'Sending…' : 'Send invite'}
        </button>
      </form>
      <ErrorBox error={invite.error} />
      {sent &&
        (emailFailed ? (
          <div className="alert alert-info">
            Invitation created for {sent}, but the email could not be sent. They can still accept it from their Invitations page after signing in.
          </div>
        ) : (
          <div className="alert alert-success">Invitation sent to {sent}.</div>
        ))}
    </section>
  )
}

function PendingInvitations() {
  const { trip } = useTrip()
  const qc = useQueryClient()
  const q = useQuery({ queryKey: ['trip-invitations', trip.id], queryFn: () => invitationsApi.forTrip(trip.id), retry: false })
  const cancel = useMutation({
    mutationFn: (id: number) => invitationsApi.cancel(trip.id, id),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['trip-invitations', trip.id] }),
  })
  const pending = (q.data ?? []).filter((i) => i.status === 'PENDING')
  if (pending.length === 0) return null
  return (
    <section className="card">
      <h2>Pending invitations</h2>
      {cancel.error && <div className="alert alert-error">{errorMessage(cancel.error)}</div>}
      <ul className="list">
        {pending.map((i) => (
          <li key={i.invitationId} className="list-row">
            <div>
              <div className="strong">{i.inviteeEmail}</div>
              <div className="muted small">
                as {titleCase(i.proposedRole)} · expires {dateTime(i.expiresAt)}
              </div>
            </div>
            <ConfirmButton message={`Cancel the invitation for ${i.inviteeEmail}?`} onConfirm={() => cancel.mutate(i.invitationId)}>
              Cancel
            </ConfirmButton>
          </li>
        ))}
      </ul>
    </section>
  )
}

export default function MembersTab() {
  const { trip, members, isOwner, me } = useTrip()
  const qc = useQueryClient()
  const refresh = () => qc.invalidateQueries({ queryKey: ['members', trip.id] })
  const changeRole = useMutation({
    mutationFn: ({ userId, role }: { userId: number; role: TripMemberRole }) => tripsApi.updateMemberRole(trip.id, userId, role),
    onSuccess: refresh,
  })
  const remove = useMutation({ mutationFn: (userId: number) => tripsApi.removeMember(trip.id, userId), onSuccess: refresh })

  const sorted = [...members].sort((a, b) => (a.role === 'OWNER' ? -1 : b.role === 'OWNER' ? 1 : a.fullName.localeCompare(b.fullName)))

  return (
    <div className="stack-lg">
      {isOwner && <InviteForm />}
      {isOwner && <PendingInvitations />}
      <section className="card">
        <h2>Members</h2>
        {(changeRole.error || remove.error) && <div className="alert alert-error">{errorMessage(changeRole.error || remove.error)}</div>}
        <ul className="list">
          {sorted.map((m) => (
            <li key={m.userId} className="list-row">
              <div className="person">
                <Avatar name={m.fullName} />
                <div>
                  <div className="strong">
                    {m.fullName} {m.userId === me?.userId && <span className="muted">(you)</span>}
                  </div>
                  <div className="muted small">
                    {m.email} · joined {shortDate(m.joinedAt)}
                  </div>
                </div>
              </div>
              <div className="actions">
                {isOwner && m.role !== 'OWNER' ? (
                  <>
                    <select
                      className="select-sm"
                      value={m.role}
                      title={roleHelp[m.role]}
                      onChange={(e) => changeRole.mutate({ userId: m.userId, role: e.target.value as TripMemberRole })}
                    >
                      <option value="EDITOR">Editor</option>
                      <option value="VIEWER">Viewer</option>
                    </select>
                    <ConfirmButton message={`Remove ${m.fullName} from this trip?`} onConfirm={() => remove.mutate(m.userId)}>
                      Remove
                    </ConfirmButton>
                  </>
                ) : (
                  <Badge tone={m.role === 'OWNER' ? 'violet' : m.role === 'EDITOR' ? 'blue' : 'neutral'}>{titleCase(m.role)}</Badge>
                )}
              </div>
            </li>
          ))}
        </ul>
      </section>
      <section className="card muted small">
        {(['OWNER', 'EDITOR', 'VIEWER'] as TripMemberRole[]).map((r) => (
          <div key={r}>
            <strong>{titleCase(r)}:</strong> {roleHelp[r]}
          </div>
        ))}
      </section>
    </div>
  )
}
