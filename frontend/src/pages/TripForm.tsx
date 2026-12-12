import { useState, type FormEvent } from 'react'
import type { TripRequest, TripResponse } from '../api/types'
import { TRIP_STATUSES } from '../api/types'
import { titleCase } from '../lib/format'
import { ErrorBox, Field } from '../components/ui'

export default function TripForm({
  initial,
  onSubmit,
  submitLabel,
  showStatus,
}: {
  initial?: TripResponse
  onSubmit: (b: TripRequest) => Promise<unknown>
  submitLabel: string
  showStatus?: boolean
}) {
  const [f, setF] = useState({
    title: initial?.title ?? '',
    destination: initial?.destination ?? '',
    description: initial?.description ?? '',
    startDate: initial?.startDate ?? '',
    endDate: initial?.endDate ?? '',
    budget: initial?.budget != null ? String(initial.budget) : '',
    status: initial?.status ?? 'PLANNED',
  })
  const [error, setError] = useState<unknown>(null)
  const [busy, setBusy] = useState(false)
  const set = (k: keyof typeof f) => (e: React.ChangeEvent<HTMLInputElement | HTMLTextAreaElement | HTMLSelectElement>) =>
    setF({ ...f, [k]: e.target.value })

  async function submit(e: FormEvent) {
    e.preventDefault()
    if (f.endDate < f.startDate) return setError(new Error('End date must be on or after the start date.'))
    setBusy(true)
    setError(null)
    try {
      const body: TripRequest = {
        title: f.title.trim(),
        destination: f.destination.trim(),
        description: f.description.trim() || undefined,
        startDate: f.startDate,
        endDate: f.endDate,
        budget: f.budget === '' ? null : Number(f.budget),
      }
      if (showStatus) body.status = f.status
      await onSubmit(body)
    } catch (err) {
      setError(err)
      setBusy(false)
    }
  }

  return (
    <form onSubmit={submit} className="stack">
      <Field label="Trip name">
        <input required maxLength={150} value={f.title} onChange={set('title')} placeholder="Goa long weekend" />
      </Field>
      <Field label="Destination">
        <input required maxLength={150} value={f.destination} onChange={set('destination')} placeholder="Goa, India" />
      </Field>
      <div className="row">
        <Field label="Start date">
          <input type="date" required value={f.startDate} onChange={set('startDate')} />
        </Field>
        <Field label="End date">
          <input type="date" required min={f.startDate || undefined} value={f.endDate} onChange={set('endDate')} />
        </Field>
      </div>
      <div className="row">
        <Field label="Budget (optional)">
          <input type="number" min="0" step="0.01" value={f.budget} onChange={set('budget')} />
        </Field>
        {showStatus && (
          <Field label="Status">
            <select value={f.status} onChange={set('status')}>
              {TRIP_STATUSES.map((s) => (
                <option key={s} value={s}>
                  {titleCase(s)}
                </option>
              ))}
            </select>
          </Field>
        )}
      </div>
      <Field label="Description (optional)">
        <textarea rows={3} maxLength={1000} value={f.description} onChange={set('description')} />
      </Field>
      <ErrorBox error={error} />
      <button className="btn btn-primary" disabled={busy}>
        {busy ? 'Saving…' : submitLabel}
      </button>
    </form>
  )
}
