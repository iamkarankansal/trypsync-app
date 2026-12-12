import { useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { tripsApi } from '../api/endpoints'
import type { TripResponse } from '../api/types'
import { daysBetween, shortDate, titleCase } from '../lib/format'
import { Badge, Empty, ErrorBox, Modal, Spinner } from '../components/ui'
import { useAuth } from '../auth/AuthContext'
import TripForm from './TripForm'

const today = () => new Date().toISOString().slice(0, 10)

function phase(t: TripResponse): 'upcoming' | 'ongoing' | 'past' {
  const d = today()
  if (t.endDate < d) return 'past'
  if (t.startDate > d) return 'upcoming'
  return 'ongoing'
}

const statusTone: Record<string, string> = { PLANNED: 'blue', ACTIVE: 'green', COMPLETED: 'neutral', CANCELLED: 'red' }

function TripCard({ t, mine }: { t: TripResponse; mine: boolean }) {
  const p = phase(t)
  const until = daysBetween(today(), t.startDate) - 1
  return (
    <Link to={`/trips/${t.id}`} className={`trip-card trip-${p}`}>
      <div className="trip-card-top">
        <span className="trip-dest">📍 {t.destination}</span>
        {t.status ? <Badge tone={statusTone[t.status]}>{titleCase(t.status)}</Badge> : null}
      </div>
      <h3>{t.title}</h3>
      <div className="muted small">
        {shortDate(t.startDate)} – {shortDate(t.endDate)} · {daysBetween(t.startDate, t.endDate)} days
      </div>
      <div className="trip-card-foot small">
        <span className="muted">{mine ? 'You organise' : `By ${t.ownerName}`}</span>
        <span className={`phase phase-${p}`}>
          {p === 'ongoing' ? 'Happening now' : p === 'upcoming' ? (until === 0 ? 'Starts tomorrow' : `In ${until + 1} days`) : 'Finished'}
        </span>
      </div>
    </Link>
  )
}

export default function TripsPage() {
  const { user } = useAuth()
  const qc = useQueryClient()
  const nav = useNavigate()
  const [creating, setCreating] = useState(false)
  const [filter, setFilter] = useState<'all' | 'upcoming' | 'past'>('all')
  const trips = useQuery({ queryKey: ['trips'], queryFn: tripsApi.list })

  const list = (trips.data ?? [])
    .filter((t) => (filter === 'all' ? true : filter === 'past' ? phase(t) === 'past' : phase(t) !== 'past'))
    .sort((a, b) => a.startDate.localeCompare(b.startDate))

  return (
    <>
      <div className="page-head">
        <div>
          <h1>Your trips</h1>
          <p className="muted">Trips you organise or were invited to.</p>
        </div>
        <button className="btn btn-primary" onClick={() => setCreating(true)}>
          + New trip
        </button>
      </div>

      <div className="tabs tabs-pill">
        {(['all', 'upcoming', 'past'] as const).map((f) => (
          <button key={f} className={filter === f ? 'active' : ''} onClick={() => setFilter(f)}>
            {titleCase(f)}
          </button>
        ))}
      </div>

      {trips.isLoading ? (
        <Spinner />
      ) : trips.error ? (
        <ErrorBox error={trips.error} onRetry={() => trips.refetch()} />
      ) : list.length === 0 ? (
        <Empty icon="🧳" title={filter === 'all' ? 'No trips yet' : `No ${filter} trips`}>
          {filter === 'all' && (
            <button className="btn btn-primary" onClick={() => setCreating(true)}>
              Plan your first trip
            </button>
          )}
        </Empty>
      ) : (
        <div className="grid">
          {list.map((t) => (
            <TripCard key={t.id} t={t} mine={user?.id === t.ownerId} />
          ))}
        </div>
      )}

      {creating && (
        <Modal title="New trip" onClose={() => setCreating(false)}>
          <TripForm
            submitLabel="Create trip"
            onSubmit={async (b) => {
              const t = await tripsApi.create(b)
              await qc.invalidateQueries({ queryKey: ['trips'] })
              nav(`/trips/${t.id}`)
            }}
          />
        </Modal>
      )}
    </>
  )
}
