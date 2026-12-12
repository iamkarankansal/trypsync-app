import { useMemo, useState } from 'react'
import { NavLink, Navigate, Route, Routes, useNavigate, useParams } from 'react-router-dom'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { tripsApi } from '../../api/endpoints'
import { useAuth } from '../../auth/AuthContext'
import { date, daysBetween, money, titleCase } from '../../lib/format'
import { Badge, ConfirmButton, ErrorBox, Modal, Spinner, errorMessage } from '../../components/ui'
import TripForm from '../TripForm'
import { TripContext, type TripCtx } from './TripContext'
import OverviewTab from './OverviewTab'
import MembersTab from './MembersTab'
import ItineraryTab from './ItineraryTab'
import ExpensesTab from './ExpensesTab'
import BalancesTab from './BalancesTab'
import DocumentsTab from './DocumentsTab'

export default function TripPage() {
  const tripId = Number(useParams().tripId)
  const { user, email } = useAuth()
  const qc = useQueryClient()
  const nav = useNavigate()
  const [editing, setEditing] = useState(false)
  const [deleteError, setDeleteError] = useState<unknown>(null)

  const trip = useQuery({ queryKey: ['trip', tripId], queryFn: () => tripsApi.get(tripId), enabled: !!tripId })
  const members = useQuery({ queryKey: ['members', tripId], queryFn: () => tripsApi.members(tripId), enabled: !!tripId })

  const ctx = useMemo<TripCtx | null>(() => {
    if (!trip.data) return null
    const list = members.data ?? []
    const me = list.find((m) => (user ? m.userId === user.id : m.email.toLowerCase() === email?.toLowerCase()))
    const myRole = trip.data.myRole ?? me?.role ?? (user?.id === trip.data.ownerId ? 'OWNER' : undefined)
    return {
      trip: trip.data,
      members: list,
      me,
      myRole,
      isOwner: myRole === 'OWNER',
      canEdit: myRole === 'OWNER' || myRole === 'EDITOR',
      memberName: (id) => list.find((m) => m.userId === id)?.fullName ?? `User #${id}`,
    }
  }, [trip.data, members.data, user, email])

  if (trip.isLoading) return <Spinner />
  if (trip.error || !ctx) return <ErrorBox error={trip.error ?? new Error('Trip not found')} onRetry={() => trip.refetch()} />

  const t = ctx.trip
  const tabs = [
    ['', 'Overview'],
    ['itinerary', 'Itinerary'],
    ['expenses', 'Expenses'],
    ['balances', 'Balances'],
    ['documents', 'Documents'],
    ['members', `Members (${ctx.members.length})`],
  ]

  return (
    <TripContext.Provider value={ctx}>
      <div className="trip-hero">
        <div>
          <div className="muted small">📍 {t.destination}</div>
          <h1>{t.title}</h1>
          <div className="trip-meta">
            <span>
              {date(t.startDate)} → {date(t.endDate)}
            </span>
            <span>· {daysBetween(t.startDate, t.endDate)} days</span>
            {t.budget != null && <span>· Budget {money(t.budget)}</span>}
            {t.status && <Badge tone="blue">{titleCase(t.status)}</Badge>}
            {ctx.myRole && <Badge tone="neutral">You: {titleCase(ctx.myRole)}</Badge>}
          </div>
        </div>
        {!ctx.isOwner && ctx.me && (
          <ConfirmButton
            className="btn btn-danger-ghost"
            message={`Leave "${t.title}"? You'll need a new invitation to rejoin.`}
            onConfirm={async () => {
              try {
                await tripsApi.removeMember(tripId, ctx.me!.userId)
                qc.invalidateQueries({ queryKey: ['trips'] })
                nav('/trips')
              } catch (e) {
                setDeleteError(e)
              }
            }}
          >
            Leave trip
          </ConfirmButton>
        )}
        {ctx.isOwner && (
          <div className="actions">
            <button className="btn btn-ghost" onClick={() => setEditing(true)}>
              Edit trip
            </button>
            <ConfirmButton
              className="btn btn-danger-ghost"
              message={`Delete "${t.title}" with its itinerary, expenses and documents? This cannot be undone.`}
              onConfirm={async () => {
                try {
                  await tripsApi.remove(tripId)
                  qc.invalidateQueries({ queryKey: ['trips'] })
                  nav('/trips')
                } catch (e) {
                  setDeleteError(e)
                }
              }}
            >
              Delete
            </ConfirmButton>
          </div>
        )}
      </div>
      {deleteError ? <div className="alert alert-error">{errorMessage(deleteError)}</div> : null}

      <nav className="tabs">
        {tabs.map(([path, label]) => (
          <NavLink key={path} to={path ? `/trips/${tripId}/${path}` : `/trips/${tripId}`} end>
            {label}
          </NavLink>
        ))}
      </nav>

      <Routes>
        <Route index element={<OverviewTab />} />
        <Route path="itinerary" element={<ItineraryTab />} />
        <Route path="expenses" element={<ExpensesTab />} />
        <Route path="balances" element={<BalancesTab />} />
        <Route path="documents" element={<DocumentsTab />} />
        <Route path="members" element={<MembersTab />} />
        <Route path="*" element={<Navigate to={`/trips/${tripId}`} replace />} />
      </Routes>

      {editing && (
        <Modal title="Edit trip" onClose={() => setEditing(false)}>
          <TripForm
            initial={t}
            showStatus={t.status !== undefined}
            submitLabel="Save changes"
            onSubmit={async (b) => {
              await tripsApi.update(tripId, b)
              await Promise.all([
                qc.invalidateQueries({ queryKey: ['trip', tripId] }),
                qc.invalidateQueries({ queryKey: ['trips'] }),
              ])
              setEditing(false)
            }}
          />
        </Modal>
      )}
    </TripContext.Provider>
  )
}
