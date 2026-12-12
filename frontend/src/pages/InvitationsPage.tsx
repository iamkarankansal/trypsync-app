import { useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router-dom'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { invitationsApi } from '../api/endpoints'
import { ApiError } from '../api/client'
import { dateTime, titleCase } from '../lib/format'
import { Badge, Empty, ErrorBox, Field, Spinner, errorMessage } from '../components/ui'

const tone: Record<string, string> = { PENDING: 'amber', ACCEPTED: 'green', REJECTED: 'red', EXPIRED: 'neutral', CANCELLED: 'neutral' }

function extractToken(input: string) {
  const s = input.trim()
  try {
    return new URL(s).searchParams.get('token') ?? s
  } catch {
    return s
  }
}

export default function InvitationsPage() {
  const qc = useQueryClient()
  const nav = useNavigate()
  const mine = useQuery({ queryKey: ['my-invitations'], queryFn: invitationsApi.mine, retry: false })
  const [token, setToken] = useState('')
  const [tokenErr, setTokenErr] = useState<unknown>(null)

  const act = useMutation({
    mutationFn: ({ id, accept }: { id: number; accept: boolean }) =>
      accept ? invitationsApi.accept(id) : invitationsApi.reject(id),
    onSuccess: async (inv, { accept }) => {
      await Promise.all([
        qc.invalidateQueries({ queryKey: ['my-invitations'] }),
        qc.invalidateQueries({ queryKey: ['trips'] }),
        qc.invalidateQueries({ queryKey: ['notifications'] }),
      ])
      if (accept) nav(`/trips/${inv.tripId}`)
    },
  })

  function openToken(e: FormEvent) {
    e.preventDefault()
    const t = extractToken(token)
    if (!t) return
    setTokenErr(null)
    nav(`/invitations/accept?token=${encodeURIComponent(t)}`)
  }

  const endpointMissing = mine.error instanceof ApiError && (mine.error.status === 404 || mine.error.status === 405)
  const pending = (mine.data ?? []).filter((i) => i.status === 'PENDING')
  const past = (mine.data ?? []).filter((i) => i.status !== 'PENDING')

  return (
    <>
      <div className="page-head">
        <div>
          <h1>Invitations</h1>
          <p className="muted">Trips other people have invited you to.</p>
        </div>
      </div>

      <section className="card">
        <h2>Pending</h2>
        {mine.isLoading ? (
          <Spinner />
        ) : endpointMissing ? (
          <p className="muted">This server can't list invitations yet. Open the link from your invitation email, or paste it below.</p>
        ) : mine.error ? (
          <ErrorBox error={mine.error} onRetry={() => mine.refetch()} />
        ) : pending.length === 0 ? (
          <Empty icon="📭" title="No pending invitations" />
        ) : (
          <ul className="list">
            {pending.map((i) => (
              <li key={i.invitationId} className="list-row">
                <div>
                  <div className="strong">{i.tripTitle ?? `Trip #${i.tripId}`}</div>
                  <div className="muted small">
                    {i.invitedByName ? `From ${i.invitedByName} · ` : ''}as {titleCase(i.proposedRole)} · expires {dateTime(i.expiresAt)}
                  </div>
                </div>
                <div className="actions">
                  <button className="btn btn-sm btn-ghost" disabled={act.isPending} onClick={() => act.mutate({ id: i.invitationId, accept: false })}>
                    Decline
                  </button>
                  <button className="btn btn-sm btn-primary" disabled={act.isPending} onClick={() => act.mutate({ id: i.invitationId, accept: true })}>
                    Accept
                  </button>
                </div>
              </li>
            ))}
          </ul>
        )}
        {act.error && <div className="alert alert-error">{errorMessage(act.error)}</div>}
      </section>

      {past.length > 0 && (
        <section className="card">
          <h2>History</h2>
          <ul className="list">
            {past.map((i) => (
              <li key={i.invitationId} className="list-row">
                <div>
                  <div>{i.tripTitle ?? `Trip #${i.tripId}`}</div>
                  <div className="muted small">as {titleCase(i.proposedRole)}</div>
                </div>
                <Badge tone={tone[i.status]}>{titleCase(i.status)}</Badge>
              </li>
            ))}
          </ul>
        </section>
      )}

      <section className="card">
        <h2>Have an invitation link?</h2>
        <form onSubmit={openToken} className="row align-end">
          <Field label="Invitation link or token">
            <input value={token} onChange={(e) => setToken(e.target.value)} placeholder="http://localhost:3000/invitations/accept?token=…" />
          </Field>
          <button className="btn btn-primary" disabled={!token.trim()}>
            Open
          </button>
        </form>
        <ErrorBox error={tokenErr} />
      </section>
    </>
  )
}
