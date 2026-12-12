import { useState, type FormEvent } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { expensesApi, settlementsApi } from '../../api/endpoints'
import { ApiError } from '../../api/client'
import type { MemberBalanceResponse } from '../../api/types'
import { date, dateTime, money, round2 } from '../../lib/format'
import { Avatar, ConfirmButton, Empty, ErrorBox, Field, Modal, Spinner, errorMessage } from '../../components/ui'
import { useTrip } from './TripContext'

interface Transfer {
  fromId: number
  fromName: string
  toId: number
  toName: string
  amount: number
}

/** Greedy "who pays whom" from net balances (positive = is owed money). */
function suggestTransfers(balances: MemberBalanceResponse[]): Transfer[] {
  const debtors = balances.filter((b) => Number(b.netBalance) < -0.004).map((b) => ({ ...b, left: -Number(b.netBalance) }))
  const creditors = balances.filter((b) => Number(b.netBalance) > 0.004).map((b) => ({ ...b, left: Number(b.netBalance) }))
  debtors.sort((a, b) => b.left - a.left)
  creditors.sort((a, b) => b.left - a.left)
  const out: Transfer[] = []
  let i = 0
  let j = 0
  while (i < debtors.length && j < creditors.length) {
    const amt = round2(Math.min(debtors[i].left, creditors[j].left))
    if (amt > 0) out.push({ fromId: debtors[i].userId, fromName: debtors[i].fullName, toId: creditors[j].userId, toName: creditors[j].fullName, amount: amt })
    debtors[i].left = round2(debtors[i].left - amt)
    creditors[j].left = round2(creditors[j].left - amt)
    if (debtors[i].left <= 0.004) i++
    if (creditors[j].left <= 0.004) j++
  }
  return out
}

function SettleForm({ payeeId, amount, onDone }: { payeeId?: number; amount?: number; onDone: () => void }) {
  const { trip, members, me } = useTrip()
  const qc = useQueryClient()
  const others = members.filter((m) => m.userId !== me?.userId)
  const [to, setTo] = useState<number>(payeeId ?? others[0]?.userId ?? 0)
  const [amt, setAmt] = useState(amount ? String(amount) : '')
  const [note, setNote] = useState('')
  const [error, setError] = useState<unknown>(null)
  const [busy, setBusy] = useState(false)

  async function submit(e: FormEvent) {
    e.preventDefault()
    setBusy(true)
    setError(null)
    try {
      await settlementsApi.create(trip.id, { payeeId: to, amount: round2(Number(amt)), note: note.trim() || undefined })
      await Promise.all([
        qc.invalidateQueries({ queryKey: ['balances', trip.id] }),
        qc.invalidateQueries({ queryKey: ['settlements', trip.id] }),
        qc.invalidateQueries({ queryKey: ['settle-up', trip.id] }),
      ])
      onDone()
    } catch (err) {
      setError(err)
      setBusy(false)
    }
  }
  if (others.length === 0) return <p className="muted">Invite someone to the trip first.</p>
  return (
    <form onSubmit={submit} className="stack">
      <p className="muted small">Record money you paid to another member outside the app.</p>
      <Field label="You paid">
        <select value={to} onChange={(e) => setTo(Number(e.target.value))}>
          {others.map((m) => (
            <option key={m.userId} value={m.userId}>
              {m.fullName}
            </option>
          ))}
        </select>
      </Field>
      <Field label="Amount">
        <input type="number" required min="0.01" step="0.01" value={amt} onChange={(e) => setAmt(e.target.value)} />
      </Field>
      <Field label="Note (optional)">
        <input maxLength={500} value={note} onChange={(e) => setNote(e.target.value)} placeholder="UPI transfer" />
      </Field>
      <ErrorBox error={error} />
      <button className="btn btn-primary" disabled={busy}>
        {busy ? 'Saving…' : 'Record payment'}
      </button>
    </form>
  )
}

export default function BalancesTab() {
  const { trip, me, isOwner } = useTrip()
  const qc = useQueryClient()
  const [delError, setDelError] = useState<unknown>(null)
  const [settle, setSettle] = useState<{ payeeId?: number; amount?: number } | null>(null)
  const balances = useQuery({ queryKey: ['balances', trip.id], queryFn: () => expensesApi.balances(trip.id) })
  const settlements = useQuery({ queryKey: ['settlements', trip.id], queryFn: () => settlementsApi.list(trip.id), retry: false })

  const list = [...(balances.data ?? [])].sort((a, b) => Number(b.netBalance) - Number(a.netBalance))
  // Prefer the server's settle-up plan; fall back to computing it locally.
  const settleUp = useQuery({ queryKey: ['settle-up', trip.id], queryFn: () => expensesApi.settleUp(trip.id), retry: false })
  const transfers: Transfer[] = settleUp.data
    ? settleUp.data.map((s) => ({ fromId: s.fromUserId, fromName: s.fromName, toId: s.toUserId, toName: s.toName, amount: Number(s.amount) }))
    : suggestTransfers(list)
  const maxAbs = Math.max(1, ...list.map((b) => Math.abs(Number(b.netBalance))))
  const myBal = list.find((b) => b.userId === me?.userId)
  const settlementsMissing = settlements.error instanceof ApiError && (settlements.error.status === 404 || settlements.error.status === 405)

  return (
    <div className="stack-lg">
      {myBal && (
        <div className={`card hero-balance ${Number(myBal.netBalance) > 0.004 ? 'pos' : Number(myBal.netBalance) < -0.004 ? 'neg' : ''}`}>
          <div className="muted">Your balance</div>
          <div className="stat-value">
            {Number(myBal.netBalance) > 0.004
              ? `You are owed ${money(myBal.netBalance)}`
              : Number(myBal.netBalance) < -0.004
                ? `You owe ${money(-Number(myBal.netBalance))}`
                : 'You are all settled up'}
          </div>
        </div>
      )}

      <section className="card">
        <div className="section-head">
          <h2>Balances</h2>
          <button className="btn btn-ghost" onClick={() => setSettle({})}>
            Record a payment
          </button>
        </div>
        {balances.isLoading ? (
          <Spinner />
        ) : balances.error ? (
          <ErrorBox error={balances.error} onRetry={() => balances.refetch()} />
        ) : list.length === 0 ? (
          <Empty icon="⚖️" title="No balances yet" />
        ) : (
          <div className="table-wrap">
            <table className="table">
              <thead>
                <tr>
                  <th>Member</th>
                  <th className="right">Paid</th>
                  <th className="right">Share</th>
                  <th className="right">Sent</th>
                  <th className="right">Received</th>
                  <th className="balance-col">Net</th>
                </tr>
              </thead>
              <tbody>
                {list.map((b) => {
                  const n = Number(b.netBalance)
                  return (
                    <tr key={b.userId}>
                      <td>
                        <div className="person">
                          <Avatar name={b.fullName} size={26} /> {b.fullName}
                          {b.userId === me?.userId && <span className="muted">(you)</span>}
                        </div>
                      </td>
                      <td className="right mono">{money(b.totalPaid)}</td>
                      <td className="right mono">{money(b.totalShare)}</td>
                      <td className="right mono">{money(b.settlementsSent)}</td>
                      <td className="right mono">{money(b.settlementsReceived)}</td>
                      <td className="balance-col">
                        <div className="net">
                          <span className="net-track">
                            <span className={n >= 0 ? 'pos' : 'neg'} style={{ width: `${(Math.abs(n) / maxAbs) * 50}%`, [n >= 0 ? 'left' : 'right']: '50%' }} />
                          </span>
                          <span className={`mono ${n > 0.004 ? 'text-pos' : n < -0.004 ? 'text-neg' : 'muted'}`}>
                            {n > 0 ? '+' : ''}
                            {money(n)}
                          </span>
                        </div>
                      </td>
                    </tr>
                  )
                })}
              </tbody>
            </table>
          </div>
        )}
      </section>

      <section className="card">
        <h2>Suggested payments</h2>
        <p className="muted small">The fewest payments that settle everyone up.</p>
        {transfers.length === 0 ? (
          <p className="muted">Everyone is settled up. 🎉</p>
        ) : (
          <ul className="list">
            {transfers.map((t, i) => (
              <li key={i} className="list-row">
                <div className="person">
                  <Avatar name={t.fromName} size={26} />
                  <span>
                    <strong>{t.fromId === me?.userId ? 'You' : t.fromName}</strong> pay{t.fromId === me?.userId ? '' : 's'}{' '}
                    <strong>{t.toId === me?.userId ? 'you' : t.toName}</strong>
                  </span>
                </div>
                <div className="actions">
                  <span className="strong mono">{money(t.amount)}</span>
                  {t.fromId === me?.userId && (
                    <button className="btn btn-sm btn-primary" onClick={() => setSettle({ payeeId: t.toId, amount: t.amount })}>
                      Mark as paid
                    </button>
                  )}
                </div>
              </li>
            ))}
          </ul>
        )}
      </section>

      <section className="card">
        <h2>Payment history</h2>
        {delError ? <div className="alert alert-error">{errorMessage(delError)}</div> : null}
        {settlements.isLoading ? (
          <Spinner />
        ) : settlementsMissing ? (
          <p className="muted">This server can't list payments yet. Recorded payments still count in the balances above.</p>
        ) : settlements.error ? (
          <ErrorBox error={settlements.error} onRetry={() => settlements.refetch()} />
        ) : (settlements.data ?? []).length === 0 ? (
          <p className="muted">No payments recorded yet.</p>
        ) : (
          <ul className="list">
            {[...(settlements.data ?? [])]
              .sort((a, b) => (b.settledAt ?? b.createdAt).localeCompare(a.settledAt ?? a.createdAt))
              .map((s) => (
                <li key={s.id} className="list-row">
                  <div>
                    <div>
                      <strong>{s.payerId === me?.userId ? 'You' : s.payerName}</strong> paid{' '}
                      <strong>{s.payeeId === me?.userId ? 'you' : s.payeeName}</strong>
                    </div>
                    <div className="muted small">
                      {s.settledAt ? (s.settledAt.length === 10 ? date(s.settledAt) : dateTime(s.settledAt)) : dateTime(s.createdAt)}
                      {s.note ? ` · ${s.note}` : ''}
                    </div>
                  </div>
                  <div className="actions">
                    <span className="strong mono">{money(s.amount)}</span>
                    {(isOwner || s.payerId === me?.userId || s.payeeId === me?.userId) && (
                      <ConfirmButton
                        message="Delete this payment record? Balances will change back."
                        onConfirm={async () => {
                          setDelError(null)
                          try {
                            await settlementsApi.remove(trip.id, s.id)
                            await Promise.all(['balances', 'settlements', 'settle-up'].map((k) => qc.invalidateQueries({ queryKey: [k, trip.id] })))
                          } catch (e) {
                            setDelError(e)
                          }
                        }}
                      >
                        ✕
                      </ConfirmButton>
                    )}
                  </div>
                </li>
              ))}
          </ul>
        )}
      </section>

      {settle && (
        <Modal title="Record a payment" onClose={() => setSettle(null)}>
          <SettleForm payeeId={settle.payeeId} amount={settle.amount} onDone={() => setSettle(null)} />
        </Modal>
      )}
    </div>
  )
}
