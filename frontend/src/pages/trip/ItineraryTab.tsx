import { useState, type FormEvent } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { itineraryApi } from '../../api/endpoints'
import type { ActivityRequest, ActivityResponse, ItineraryResponse } from '../../api/types'
import { date, money, time } from '../../lib/format'
import { ConfirmButton, Empty, ErrorBox, Field, Modal, Spinner, errorMessage } from '../../components/ui'
import { useTrip } from './TripContext'
import AiPlanDialog from './AiPlanDialog'

function DayForm({ day, onDone }: { day?: ItineraryResponse; onDone: () => void }) {
  const { trip } = useTrip()
  const qc = useQueryClient()
  const [d, setD] = useState(day?.date ?? trip.startDate)
  const [note, setNote] = useState(day?.notes ?? '')
  const [error, setError] = useState<unknown>(null)
  const [busy, setBusy] = useState(false)
  async function submit(e: FormEvent) {
    e.preventDefault()
    setBusy(true)
    setError(null)
    try {
      const body = { date: d, note: note.trim() || undefined }
      if (day) await itineraryApi.update(trip.id, day.id, body)
      else await itineraryApi.create(trip.id, body)
      await qc.invalidateQueries({ queryKey: ['itinerary', trip.id] })
      onDone()
    } catch (err) {
      setError(err)
      setBusy(false)
    }
  }
  return (
    <form onSubmit={submit} className="stack">
      <Field label="Date" hint={`Trip runs ${date(trip.startDate)} to ${date(trip.endDate)}`}>
        <input type="date" required min={trip.startDate} max={trip.endDate} value={d} onChange={(e) => setD(e.target.value)} />
      </Field>
      <Field label="Notes (optional)">
        <textarea rows={3} maxLength={1000} value={note} onChange={(e) => setNote(e.target.value)} placeholder="Check out by 11, beach in the afternoon" />
      </Field>
      <ErrorBox error={error} />
      <button className="btn btn-primary" disabled={busy}>
        {busy ? 'Saving…' : day ? 'Save day' : 'Add day'}
      </button>
    </form>
  )
}

function ActivityForm({ dayId, activity, nextOrder, onDone }: { dayId: number; activity?: ActivityResponse; nextOrder: number; onDone: () => void }) {
  const { trip } = useTrip()
  const qc = useQueryClient()
  const [f, setF] = useState({
    title: activity?.title ?? '',
    location: activity?.location ?? '',
    description: activity?.description ?? '',
    startTime: activity ? time(activity.startTime) : '09:00',
    endTime: activity ? time(activity.endTime) : '10:00',
    estimatedCost: activity?.estimatedCost != null ? String(activity.estimatedCost) : '',
  })
  const [error, setError] = useState<unknown>(null)
  const [busy, setBusy] = useState(false)
  const set = (k: keyof typeof f) => (e: React.ChangeEvent<HTMLInputElement | HTMLTextAreaElement>) => setF({ ...f, [k]: e.target.value })

  async function submit(e: FormEvent) {
    e.preventDefault()
    if (f.endTime <= f.startTime) return setError(new Error('End time must be after start time.'))
    setBusy(true)
    setError(null)
    const body: ActivityRequest = {
      title: f.title.trim(),
      location: f.location.trim() || undefined,
      description: f.description.trim() || undefined,
      startTime: f.startTime.length === 5 ? f.startTime + ':00' : f.startTime,
      endTime: f.endTime.length === 5 ? f.endTime + ':00' : f.endTime,
      estimatedCost: f.estimatedCost === '' ? null : Number(f.estimatedCost),
      displayOrder: activity?.displayOrder ?? nextOrder,
    }
    try {
      if (activity) await itineraryApi.updateActivity(trip.id, dayId, activity.id, body)
      else await itineraryApi.createActivity(trip.id, dayId, body)
      await qc.invalidateQueries({ queryKey: ['itinerary', trip.id] })
      onDone()
    } catch (err) {
      setError(err)
      setBusy(false)
    }
  }
  return (
    <form onSubmit={submit} className="stack">
      <Field label="Activity">
        <input required maxLength={150} value={f.title} onChange={set('title')} placeholder="Snorkelling at Grande Island" />
      </Field>
      <div className="row">
        <Field label="Starts">
          <input type="time" required value={f.startTime} onChange={set('startTime')} />
        </Field>
        <Field label="Ends">
          <input type="time" required value={f.endTime} onChange={set('endTime')} />
        </Field>
      </div>
      <div className="row">
        <Field label="Location (optional)">
          <input maxLength={200} value={f.location} onChange={set('location')} />
        </Field>
        <Field label="Estimated cost (optional)">
          <input type="number" min="0" step="0.01" value={f.estimatedCost} onChange={set('estimatedCost')} />
        </Field>
      </div>
      <Field label="Details (optional)">
        <textarea rows={2} maxLength={1000} value={f.description} onChange={set('description')} />
      </Field>
      <ErrorBox error={error} />
      <button className="btn btn-primary" disabled={busy}>
        {busy ? 'Saving…' : activity ? 'Save activity' : 'Add activity'}
      </button>
    </form>
  )
}

type Dialog =
  | { kind: 'day'; day?: ItineraryResponse }
  | { kind: 'activity'; dayId: number; activity?: ActivityResponse; nextOrder: number }
  | { kind: 'ai' }
  | null

export default function ItineraryTab() {
  const { trip, canEdit } = useTrip()
  const qc = useQueryClient()
  const [dialog, setDialog] = useState<Dialog>(null)
  const [actionError, setActionError] = useState<unknown>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const q = useQuery({ queryKey: ['itinerary', trip.id], queryFn: () => itineraryApi.list(trip.id) })
  const refresh = () => qc.invalidateQueries({ queryKey: ['itinerary', trip.id] })

  async function run(fn: () => Promise<unknown>) {
    setActionError(null)
    try {
      await fn()
      await refresh()
    } catch (e) {
      setActionError(e)
    }
  }

  const days = [...(q.data ?? [])].sort((a, b) => a.date.localeCompare(b.date))
  const totalCost = days.flatMap((d) => d.activities ?? []).reduce((s, a) => s + Number(a.estimatedCost ?? 0), 0)

  return (
    <div className="stack-lg">
      <div className="section-head">
        <div className="muted">
          {days.length} {days.length === 1 ? 'day' : 'days'} planned{totalCost > 0 && ` · est. ${money(totalCost)}`}
        </div>
        {canEdit && (
          <div className="actions">
            <button className="btn btn-ghost" onClick={() => setDialog({ kind: 'ai' })}>
              ✨ Plan with AI
            </button>
            <button className="btn btn-primary" onClick={() => setDialog({ kind: 'day' })}>
              + Add day
            </button>
          </div>
        )}
      </div>
      {actionError ? <div className="alert alert-error">{errorMessage(actionError)}</div> : null}
      {notice && (
        <div className="alert alert-success">
          <span>{notice}</span>
          <button className="btn btn-sm btn-ghost" onClick={() => setNotice(null)}>
            OK
          </button>
        </div>
      )}

      {q.isLoading ? (
        <Spinner />
      ) : q.error ? (
        <ErrorBox error={q.error} onRetry={() => q.refetch()} />
      ) : days.length === 0 ? (
        <Empty icon="🗓️" title="No itinerary yet">
          {canEdit ? 'Add a day yourself, or let ✨ Plan with AI draft the whole trip.' : 'The organisers have not planned any days yet.'}
        </Empty>
      ) : (
        <ol className="timeline">
          {days.map((day, idx) => {
            const acts = [...(day.activities ?? [])].sort(
              (a, b) => (a.displayOrder ?? 0) - (b.displayOrder ?? 0) || a.startTime.localeCompare(b.startTime),
            )
            const nextOrder = acts.reduce((m, a) => Math.max(m, a.displayOrder ?? 0), 0) + 1
            return (
              <li key={day.id} className="card day">
                <div className="day-head">
                  <div>
                    <div className="day-num">Day {idx + 1}</div>
                    <h3>{date(day.date)}</h3>
                    {day.notes && <p className="muted pre">{day.notes}</p>}
                  </div>
                  {canEdit && (
                    <div className="actions">
                      <button className="btn btn-sm btn-ghost" onClick={() => setDialog({ kind: 'day', day })}>
                        Edit
                      </button>
                      <ConfirmButton message="Delete this day and all its activities?" onConfirm={() => run(() => itineraryApi.remove(trip.id, day.id))}>
                        Delete
                      </ConfirmButton>
                    </div>
                  )}
                </div>
                {acts.length > 0 && (
                  <ul className="activities">
                    {acts.map((a) => (
                      <li key={a.id} className="activity">
                        <div className="activity-time">
                          {time(a.startTime)}
                          <span className="muted">–{time(a.endTime)}</span>
                        </div>
                        <div className="grow">
                          <div className="strong">{a.title}</div>
                          <div className="muted small">
                            {[a.location && `📍 ${a.location}`, a.estimatedCost != null && `≈ ${money(a.estimatedCost)}`].filter(Boolean).join(' · ')}
                          </div>
                          {a.description && <div className="small pre">{a.description}</div>}
                        </div>
                        {canEdit && (
                          <div className="actions">
                            <button className="btn btn-sm btn-ghost" onClick={() => setDialog({ kind: 'activity', dayId: day.id, activity: a, nextOrder })}>
                              Edit
                            </button>
                            <ConfirmButton message={`Delete "${a.title}"?`} onConfirm={() => run(() => itineraryApi.removeActivity(trip.id, day.id, a.id))}>
                              ✕
                            </ConfirmButton>
                          </div>
                        )}
                      </li>
                    ))}
                  </ul>
                )}
                {canEdit && (
                  <button className="btn btn-sm btn-link" onClick={() => setDialog({ kind: 'activity', dayId: day.id, nextOrder })}>
                    + Add activity
                  </button>
                )}
              </li>
            )
          })}
        </ol>
      )}

      {dialog?.kind === 'day' && (
        <Modal title={dialog.day ? 'Edit day' : 'Add a day'} onClose={() => setDialog(null)}>
          <DayForm day={dialog.day} onDone={() => setDialog(null)} />
        </Modal>
      )}
      {dialog?.kind === 'ai' && (
        <Modal title="✨ Plan with AI" wide onClose={() => setDialog(null)}>
          <AiPlanDialog
            existing={days}
            onDone={(msg) => {
              setDialog(null)
              setNotice(msg)
            }}
          />
        </Modal>
      )}
      {dialog?.kind === 'activity' && (
        <Modal title={dialog.activity ? 'Edit activity' : 'Add activity'} onClose={() => setDialog(null)}>
          <ActivityForm dayId={dialog.dayId} activity={dialog.activity} nextOrder={dialog.nextOrder} onDone={() => setDialog(null)} />
        </Modal>
      )}
    </div>
  )
}
