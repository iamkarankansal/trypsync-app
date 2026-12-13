import { useState, type FormEvent } from 'react'
import { useQueryClient } from '@tanstack/react-query'
import { aiPlannerApi } from '../../api/endpoints'
import type { AiPlanResponse, ApplyAiPlanResponse, ItineraryResponse } from '../../api/types'
import { date, daysBetween, money, time, titleCase } from '../../lib/format'
import { Badge, ErrorBox, Field } from '../../components/ui'
import { useTrip } from './TripContext'

/**
 * "Plan with AI": the AI agent drafts a day-by-day plan with costs (preview),
 * the user picks the days to keep and saves them to the itinerary (apply).
 */
export default function AiPlanDialog({ existing, onDone }: { existing: ItineraryResponse[]; onDone: (msg: string) => void }) {
  const { trip, members, isOwner } = useTrip()
  const qc = useQueryClient()
  const [form, setForm] = useState({
    budget: trip.budget != null ? String(trip.budget) : '',
    currency: 'INR',
    travellers: String(Math.max(1, members.length)),
    origin: '',
    preferences: '',
  })
  const [plan, setPlan] = useState<AiPlanResponse | null>(null)
  const [picked, setPicked] = useState<Set<string>>(new Set())
  const [replace, setReplace] = useState(false)
  const [setBudget, setSetBudget] = useState(false)
  const [showDetails, setShowDetails] = useState(false)
  const [busy, setBusy] = useState<'plan' | 'apply' | null>(null)
  const [error, setError] = useState<unknown>(null)
  const set = (k: keyof typeof form) => (e: React.ChangeEvent<HTMLInputElement | HTMLTextAreaElement>) =>
    setForm({ ...form, [k]: e.target.value })

  const existingDates = new Set(existing.map((d) => d.date))
  const tripDays = daysBetween(trip.startDate, trip.endDate)

  async function generate(e: FormEvent) {
    e.preventDefault()
    setBusy('plan')
    setError(null)
    try {
      const p = await aiPlannerApi.preview(trip.id, {
        budget: form.budget === '' ? null : Number(form.budget),
        currency: form.currency.trim().toUpperCase() || undefined,
        travellers: Number(form.travellers) || 1,
        origin: form.origin.trim() || undefined,
        preferences: form.preferences.trim() || undefined,
      })
      setPlan(p)
      setPicked(new Set(p.days.filter((d) => !existingDates.has(d.date)).map((d) => d.date)))
    } catch (err) {
      setError(err)
    } finally {
      setBusy(null)
    }
  }

  async function apply() {
    if (!plan) return
    setBusy('apply')
    setError(null)
    try {
      const res: ApplyAiPlanResponse = await aiPlannerApi.apply(trip.id, {
        days: plan.days.filter((d) => picked.has(d.date)),
        existingDays: replace ? 'REPLACE' : 'SKIP',
        budget: setBudget ? plan.totalEstimatedCost : undefined,
      })
      await Promise.all([
        qc.invalidateQueries({ queryKey: ['itinerary', trip.id] }),
        res.budgetUpdated && qc.invalidateQueries({ queryKey: ['trip', trip.id] }),
        res.budgetUpdated && qc.invalidateQueries({ queryKey: ['trips'] }),
      ])
      const parts = [`${res.daysCreated + res.daysReplaced} day(s) and ${res.activitiesCreated} activities added`]
      if (res.skippedDates.length) parts.push(`${res.skippedDates.length} day(s) kept as they were`)
      if (res.budgetUpdated) parts.push('trip budget updated')
      onDone(parts.join(', ') + '.')
    } catch (err) {
      setError(err)
      setBusy(null)
    }
  }

  if (!plan) {
    return (
      <form onSubmit={generate} className="stack">
        <p className="muted">
          The AI agent plans {tripDays} {tripDays === 1 ? 'day' : 'days'} in <strong>{trip.destination}</strong> ({date(trip.startDate)} to{' '}
          {date(trip.endDate)}) using live weather, places and prices. You can review everything before it is saved.
        </p>
        <div className="row">
          <Field label="Total budget (optional)" hint="For the whole group">
            <input type="number" min="1" step="1" value={form.budget} onChange={set('budget')} placeholder="50000" />
          </Field>
          <Field label="Currency">
            <input required maxLength={3} pattern="[A-Za-z]{3}" value={form.currency} onChange={set('currency')} />
          </Field>
          <Field label="Travellers">
            <input type="number" required min="1" max="50" value={form.travellers} onChange={set('travellers')} />
          </Field>
        </div>
        <Field label="Travelling from (optional)">
          <input maxLength={200} value={form.origin} onChange={set('origin')} placeholder="Delhi" />
        </Field>
        <Field label="Preferences (optional)">
          <textarea rows={3} maxLength={1000} value={form.preferences} onChange={set('preferences')} placeholder="Beaches, seafood, one relaxed day, no early mornings" />
        </Field>
        <ErrorBox error={error} />
        <button className="btn btn-primary" disabled={busy !== null}>
          {busy === 'plan' ? 'Planning… this can take a minute or two' : '✨ Generate plan'}
        </button>
      </form>
    )
  }

  const clashes = plan.days.filter((d) => picked.has(d.date) && existingDates.has(d.date)).length
  const toggle = (d: string) => {
    const next = new Set(picked)
    if (next.has(d)) next.delete(d)
    else next.add(d)
    setPicked(next)
  }

  return (
    <div className="stack">
      <div className="ai-summary">
        <p>{plan.summary}</p>
        <div className="row ai-stats">
          <div>
            <div className="muted small">Estimated total</div>
            <div className="strong">
              {money(plan.totalEstimatedCost)} {plan.currency}
            </div>
          </div>
          {plan.withinBudget != null && (
            <div>
              <Badge tone={plan.withinBudget ? 'green' : 'amber'}>{plan.withinBudget ? 'Within budget' : 'Over budget'}</Badge>
            </div>
          )}
        </div>
      </div>

      {plan.budgetBreakdown.length > 0 && (
        <div className="table-wrap">
          <table className="table">
            <thead>
              <tr>
                <th>Category</th>
                <th>What it covers</th>
                <th className="right">Amount</th>
              </tr>
            </thead>
            <tbody>
              {plan.budgetBreakdown.map((b, i) => (
                <tr key={i}>
                  <td>{titleCase(b.category)}</td>
                  <td className="muted">{b.note}</td>
                  <td className="right">{money(b.amount)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      <div className="stack ai-days">
        {plan.days.map((d) => (
          <div key={d.date} className={`card ai-day ${picked.has(d.date) ? '' : 'ai-day-off'}`}>
            <label className="check">
              <input type="checkbox" checked={picked.has(d.date)} onChange={() => toggle(d.date)} />
              <span className="strong">{date(d.date)}</span>
              {existingDates.has(d.date) && <Badge tone="amber">already planned</Badge>}
            </label>
            {d.note && <p className="muted small">{d.note}</p>}
            <ul className="activities">
              {d.activities.map((a, i) => (
                <li key={i} className="activity">
                  <div className="activity-time">
                    {time(a.startTime)}
                    <span className="muted">–{time(a.endTime)}</span>
                  </div>
                  <div className="grow">
                    <div className="strong">{a.title}</div>
                    <div className="muted small">
                      {[a.location && `📍 ${a.location}`, a.estimatedCost != null && `≈ ${money(a.estimatedCost)}`].filter(Boolean).join(' · ')}
                    </div>
                    {a.description && <div className="small">{a.description}</div>}
                  </div>
                </li>
              ))}
            </ul>
          </div>
        ))}
      </div>

      {plan.tips.length > 0 && (
        <div className="alert alert-info ai-tips">
          <ul>
            {plan.tips.map((t, i) => (
              <li key={i}>{t}</li>
            ))}
          </ul>
        </div>
      )}

      {plan.details && (
        <div>
          <button type="button" className="btn btn-sm btn-link" onClick={() => setShowDetails(!showDetails)}>
            {showDetails ? 'Hide' : 'Show'} the agent's full notes
          </button>
          {showDetails && <pre className="ai-details">{plan.details}</pre>}
        </div>
      )}

      {clashes > 0 && (
        <label className="check">
          <input type="checkbox" checked={replace} onChange={(e) => setReplace(e.target.checked)} />
          <span>Replace my {clashes} already planned day(s) (otherwise they are kept)</span>
        </label>
      )}
      {isOwner && (
        <label className="check">
          <input type="checkbox" checked={setBudget} onChange={(e) => setSetBudget(e.target.checked)} />
          <span>Set the trip budget to {money(plan.totalEstimatedCost)}</span>
        </label>
      )}

      <ErrorBox error={error} />
      <div className="row">
        <button type="button" className="btn btn-ghost" disabled={busy !== null} onClick={() => setPlan(null)}>
          ← Change inputs
        </button>
        <button type="button" className="btn btn-primary" disabled={busy !== null || picked.size === 0} onClick={apply}>
          {busy === 'apply' ? 'Saving…' : `Add ${picked.size} day(s) to itinerary`}
        </button>
      </div>
      <p className="muted small">AI-generated: check prices, timings and bookings before you go.{plan.model && ` Model: ${plan.model}.`}</p>
    </div>
  )
}
