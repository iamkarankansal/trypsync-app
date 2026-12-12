import { useMemo, useState, type FormEvent } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { expensesApi } from '../../api/endpoints'
import { ApiError } from '../../api/client'
import type { ExpenseCategory, ExpenseResponse } from '../../api/types'
import { EXPENSE_CATEGORIES } from '../../api/types'
import { date, equalSplit, money, round2, titleCase } from '../../lib/format'
import { Avatar, Badge, ConfirmButton, Empty, ErrorBox, Field, Modal, Spinner, errorMessage } from '../../components/ui'
import { useTrip } from './TripContext'

const categoryIcon: Record<ExpenseCategory, string> = {
  ACCOMMODATION: '🏨',
  TRANSPORT: '🚕',
  FOOD: '🍽️',
  ACTIVITIES: '🎟️',
  SHOPPING: '🛍️',
  OTHER: '🧾',
}

function invalidateMoney(qc: ReturnType<typeof useQueryClient>, tripId: number) {
  return Promise.all([
    qc.invalidateQueries({ queryKey: ['expenses', tripId] }),
    qc.invalidateQueries({ queryKey: ['balances', tripId] }),
    qc.invalidateQueries({ queryKey: ['settle-up', tripId] }),
  ])
}

function ExpenseForm({ expense, onDone }: { expense?: ExpenseResponse; onDone: () => void }) {
  const { trip, members, me } = useTrip()
  const qc = useQueryClient()
  const today = new Date().toISOString().slice(0, 10)
  const [f, setF] = useState({
    title: expense?.title ?? '',
    description: expense?.description ?? '',
    category: expense?.category ?? ('FOOD' as ExpenseCategory),
    amount: expense ? String(expense.amount) : '',
    expenseDate: expense?.expenseDate ?? (today >= trip.startDate && today <= trip.endDate ? today : trip.startDate),
    paidById: String(expense?.paidById ?? me?.userId ?? ''),
  })
  const [mode, setMode] = useState<'equal' | 'custom'>(() => {
    if (!expense) return 'equal'
    const shares = expense.splits.map((s) => Number(s.shareAmount))
    const eq = equalSplit(Number(expense.amount), shares.length)
    return shares.every((s, i) => Math.abs(s - eq[i]) < 0.011) ? 'equal' : 'custom'
  })
  const [selected, setSelected] = useState<Set<number>>(
    () => new Set(expense ? expense.splits.map((s) => s.userId) : members.map((m) => m.userId)),
  )
  const [custom, setCustom] = useState<Record<number, string>>(() =>
    Object.fromEntries((expense?.splits ?? []).map((s) => [s.userId, String(s.shareAmount)])),
  )
  const [error, setError] = useState<unknown>(null)
  const [busy, setBusy] = useState(false)
  const set = (k: keyof typeof f) => (e: React.ChangeEvent<HTMLInputElement | HTMLTextAreaElement | HTMLSelectElement>) =>
    setF({ ...f, [k]: e.target.value })

  const amount = Number(f.amount) || 0
  const chosen = members.filter((m) => selected.has(m.userId))
  const equal = equalSplit(amount, chosen.length)
  const customTotal = round2(chosen.reduce((s, m) => s + (Number(custom[m.userId]) || 0), 0))
  const remaining = round2(amount - customTotal)

  function toggle(id: number) {
    const next = new Set(selected)
    if (next.has(id)) next.delete(id)
    else next.add(id)
    setSelected(next)
  }

  async function submit(e: FormEvent) {
    e.preventDefault()
    if (chosen.length === 0) return setError(new Error('Pick at least one person to split with.'))
    if (mode === 'custom' && Math.abs(remaining) > 0.001)
      return setError(new Error(`Shares must add up to ${money(amount)} (off by ${money(remaining)}).`))
    const splits = chosen.map((m, i) => ({
      userId: m.userId,
      shareAmount: mode === 'equal' ? equal[i] : round2(Number(custom[m.userId]) || 0),
    }))
    setBusy(true)
    setError(null)
    const body = {
      title: f.title.trim(),
      description: f.description.trim() || undefined,
      category: f.category,
      amount: round2(amount),
      expenseDate: f.expenseDate,
      paidById: f.paidById ? Number(f.paidById) : undefined,
      splits,
    }
    try {
      if (expense) await expensesApi.update(trip.id, expense.id, body)
      else await expensesApi.create(trip.id, body)
      await invalidateMoney(qc, trip.id)
      onDone()
    } catch (err) {
      setError(err)
      setBusy(false)
    }
  }

  return (
    <form onSubmit={submit} className="stack">
      <div className="row">
        <Field label="What was it?">
          <input required maxLength={150} value={f.title} onChange={set('title')} placeholder="Dinner at Thalassa" />
        </Field>
        <Field label="Amount">
          <input type="number" required min="0.01" step="0.01" value={f.amount} onChange={set('amount')} />
        </Field>
      </div>
      <div className="row">
        <Field label="Category">
          <select value={f.category} onChange={set('category')}>
            {EXPENSE_CATEGORIES.map((c) => (
              <option key={c} value={c}>
                {categoryIcon[c]} {titleCase(c)}
              </option>
            ))}
          </select>
        </Field>
        <Field label="Date">
          <input type="date" required value={f.expenseDate} onChange={set('expenseDate')} />
        </Field>
      </div>
      <div className="row">
        <Field label="Paid by">
          <select value={f.paidById} onChange={set('paidById')}>
            {members.map((m) => (
              <option key={m.userId} value={m.userId}>
                {m.userId === me?.userId ? `${m.fullName} (you)` : m.fullName}
              </option>
            ))}
          </select>
        </Field>
        <Field label="Notes (optional)">
          <input maxLength={1000} value={f.description} onChange={set('description')} />
        </Field>
      </div>

      <div className="split-box">
        <div className="split-head">
          <strong>Split between</strong>
          <div className="seg">
            <button type="button" className={mode === 'equal' ? 'active' : ''} onClick={() => setMode('equal')}>
              Equally
            </button>
            <button type="button" className={mode === 'custom' ? 'active' : ''} onClick={() => setMode('custom')}>
              Custom amounts
            </button>
          </div>
        </div>
        <ul className="split-list">
          {members.map((m) => {
            const on = selected.has(m.userId)
            const idx = chosen.findIndex((c) => c.userId === m.userId)
            return (
              <li key={m.userId} className={on ? '' : 'off'}>
                <label className="check">
                  <input type="checkbox" checked={on} onChange={() => toggle(m.userId)} />
                  <Avatar name={m.fullName} size={24} /> {m.fullName}
                </label>
                {on &&
                  (mode === 'equal' ? (
                    <span className="mono">{money(equal[idx])}</span>
                  ) : (
                    <input
                      className="input-sm"
                      type="number"
                      min="0"
                      step="0.01"
                      value={custom[m.userId] ?? ''}
                      onChange={(e) => setCustom({ ...custom, [m.userId]: e.target.value })}
                    />
                  ))}
              </li>
            )
          })}
        </ul>
        {mode === 'custom' && (
          <div className={`small ${Math.abs(remaining) > 0.001 ? 'text-warn' : 'muted'}`}>
            {Math.abs(remaining) < 0.001 ? 'Shares add up ✓' : remaining > 0 ? `${money(remaining)} left to assign` : `${money(-remaining)} over the total`}
          </div>
        )}
      </div>
      <ErrorBox error={error} />
      <button className="btn btn-primary" disabled={busy}>
        {busy ? 'Saving…' : expense ? 'Save expense' : 'Add expense'}
      </button>
    </form>
  )
}

export default function ExpensesTab() {
  const { trip, me, isOwner } = useTrip()
  const qc = useQueryClient()
  const [dialog, setDialog] = useState<{ expense?: ExpenseResponse } | null>(null)
  const [cat, setCat] = useState<ExpenseCategory | 'ALL'>('ALL')
  const [actionError, setActionError] = useState<unknown>(null)
  const q = useQuery({ queryKey: ['expenses', trip.id], queryFn: () => expensesApi.list(trip.id) })

  const list = useMemo(
    () => [...(q.data ?? [])].sort((a, b) => b.expenseDate.localeCompare(a.expenseDate) || b.id - a.id),
    [q.data],
  )
  const shown = cat === 'ALL' ? list : list.filter((e) => e.category === cat)
  const total = list.reduce((s, e) => s + Number(e.amount), 0)
  const mine = list.reduce((s, e) => s + Number(e.splits.find((x) => x.userId === me?.userId)?.shareAmount ?? 0), 0)
  const byCat = EXPENSE_CATEGORIES.map((c) => ({ c, sum: list.filter((e) => e.category === c).reduce((s, e) => s + Number(e.amount), 0) })).filter((x) => x.sum > 0)

  const listMissing = q.error instanceof ApiError && (q.error.status === 404 || q.error.status === 405)

  return (
    <div className="stack-lg">
      <div className="stats">
        <div className="stat">
          <div className="stat-label">Total spent</div>
          <div className="stat-value">{money(total)}</div>
          {trip.budget != null && <div className="muted small">of {money(trip.budget)} budget</div>}
        </div>
        <div className="stat">
          <div className="stat-label">Your share</div>
          <div className="stat-value">{money(mine)}</div>
        </div>
        <div className="stat">
          <div className="stat-label">Expenses</div>
          <div className="stat-value">{list.length}</div>
        </div>
      </div>
      {trip.budget != null && Number(trip.budget) > 0 && (
        <div className="budget-bar" title={`${Math.round((total / Number(trip.budget)) * 100)}% of budget`}>
          <div className={total > Number(trip.budget) ? 'over' : ''} style={{ width: `${Math.min(100, (total / Number(trip.budget)) * 100)}%` }} />
        </div>
      )}
      {byCat.length > 0 && (
        <div className="cat-bars">
          {byCat.map(({ c, sum }) => (
            <div key={c} className="cat-bar">
              <span className="cat-name">
                {categoryIcon[c]} {titleCase(c)}
              </span>
              <span className="cat-track">
                <span style={{ width: `${(sum / total) * 100}%` }} />
              </span>
              <span className="mono small">{money(sum)}</span>
            </div>
          ))}
        </div>
      )}

      <div className="section-head">
        <div className="tabs tabs-pill">
          <button className={cat === 'ALL' ? 'active' : ''} onClick={() => setCat('ALL')}>
            All
          </button>
          {EXPENSE_CATEGORIES.map((c) => (
            <button key={c} className={cat === c ? 'active' : ''} onClick={() => setCat(c)} title={titleCase(c)}>
              {categoryIcon[c]}
            </button>
          ))}
        </div>
        <button className="btn btn-primary" onClick={() => setDialog({})}>
          + Add expense
        </button>
      </div>
      {actionError ? <div className="alert alert-error">{errorMessage(actionError)}</div> : null}

      {q.isLoading ? (
        <Spinner />
      ) : listMissing ? (
        <div className="alert alert-info">This server can't list expenses yet. You can still add expenses; balances update on the Balances tab.</div>
      ) : q.error ? (
        <ErrorBox error={q.error} onRetry={() => q.refetch()} />
      ) : shown.length === 0 ? (
        <Empty icon="💸" title="No expenses yet">
          Add what you paid for and TripSync works out who owes whom.
        </Empty>
      ) : (
        <ul className="card list">
          {shown.map((e) => {
            const myShare = e.splits.find((s) => s.userId === me?.userId)?.shareAmount
            const canChange = isOwner || e.paidById === me?.userId
            return (
              <li key={e.id} className="list-row expense">
                <span className="cat-icon">{categoryIcon[e.category]}</span>
                <div className="grow">
                  <div className="strong">{e.title}</div>
                  <div className="muted small">
                    {date(e.expenseDate)} · paid by {e.paidById === me?.userId ? 'you' : e.paidByName} · split {e.splits.length} ways
                    {e.description ? ` · ${e.description}` : ''}
                  </div>
                </div>
                <div className="right">
                  <div className="strong mono">{money(e.amount)}</div>
                  {myShare != null && <div className="muted small">your share {money(myShare)}</div>}
                </div>
                {canChange && (
                  <div className="actions">
                    <button className="btn btn-sm btn-ghost" onClick={() => setDialog({ expense: e })}>
                      Edit
                    </button>
                    <ConfirmButton
                      message={`Delete "${e.title}"?`}
                      onConfirm={async () => {
                        setActionError(null)
                        try {
                          await expensesApi.remove(trip.id, e.id)
                          await invalidateMoney(qc, trip.id)
                        } catch (err) {
                          setActionError(err)
                        }
                      }}
                    >
                      ✕
                    </ConfirmButton>
                  </div>
                )}
              </li>
            )
          })}
        </ul>
      )}
      {cat !== 'ALL' && shown.length > 0 && <Badge>{shown.length} shown</Badge>}

      {dialog && (
        <Modal title={dialog.expense ? 'Edit expense' : 'Add expense'} onClose={() => setDialog(null)} wide>
          <ExpenseForm expense={dialog.expense} onDone={() => setDialog(null)} />
        </Modal>
      )}
    </div>
  )
}
