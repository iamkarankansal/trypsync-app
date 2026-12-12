import { Link } from 'react-router-dom'
import { useQuery } from '@tanstack/react-query'
import { documentsApi, expensesApi, itineraryApi } from '../../api/endpoints'
import { date, money, time } from '../../lib/format'
import { Avatar } from '../../components/ui'
import { useTrip } from './TripContext'

export default function OverviewTab() {
  const { trip, members, me } = useTrip()
  const base = `/trips/${trip.id}`
  const itinerary = useQuery({ queryKey: ['itinerary', trip.id], queryFn: () => itineraryApi.list(trip.id) })
  const balances = useQuery({ queryKey: ['balances', trip.id], queryFn: () => expensesApi.balances(trip.id) })
  const expenses = useQuery({ queryKey: ['expenses', trip.id], queryFn: () => expensesApi.list(trip.id), retry: false })
  const docs = useQuery({ queryKey: ['documents', trip.id], queryFn: () => documentsApi.list(trip.id) })

  const today = new Date().toISOString().slice(0, 10)
  const days = [...(itinerary.data ?? [])].sort((a, b) => a.date.localeCompare(b.date))
  const next = days.find((d) => d.date >= today) ?? days[0]
  const totalPaid = (balances.data ?? []).reduce((s, b) => s + Number(b.totalPaid), 0)
  const total = expenses.data ? expenses.data.reduce((s, e) => s + Number(e.amount), 0) : totalPaid
  const myNet = Number(balances.data?.find((b) => b.userId === me?.userId)?.netBalance ?? 0)

  return (
    <div className="overview">
      <div className="stats">
        <Link to={`${base}/itinerary`} className="stat stat-link">
          <div className="stat-label">Days planned</div>
          <div className="stat-value">{days.length}</div>
          <div className="muted small">{days.reduce((s, d) => s + (d.activities?.length ?? 0), 0)} activities</div>
        </Link>
        <Link to={`${base}/expenses`} className="stat stat-link">
          <div className="stat-label">Spent</div>
          <div className="stat-value">{money(total)}</div>
          {trip.budget != null && <div className="muted small">of {money(trip.budget)}</div>}
        </Link>
        <Link to={`${base}/balances`} className="stat stat-link">
          <div className="stat-label">Your balance</div>
          <div className={`stat-value ${myNet > 0.004 ? 'text-pos' : myNet < -0.004 ? 'text-neg' : ''}`}>
            {myNet > 0.004 ? `+${money(myNet)}` : myNet < -0.004 ? money(myNet) : 'Settled'}
          </div>
          <div className="muted small">{myNet > 0.004 ? 'you are owed' : myNet < -0.004 ? 'you owe' : ''}</div>
        </Link>
        <Link to={`${base}/documents`} className="stat stat-link">
          <div className="stat-label">Documents</div>
          <div className="stat-value">{docs.data?.length ?? '—'}</div>
        </Link>
      </div>

      <div className="two-col">
        <section className="card">
          <h2>About</h2>
          <p className={trip.description ? 'pre' : 'muted'}>{trip.description || 'No description.'}</p>
          <div className="muted small">Organised by {trip.ownerName}</div>
        </section>

        <section className="card">
          <div className="section-head">
            <h2>{next && next.date >= today ? 'Coming up' : 'Itinerary'}</h2>
            <Link to={`${base}/itinerary`} className="small">
              See all →
            </Link>
          </div>
          {next ? (
            <>
              <div className="strong">{date(next.date)}</div>
              {(next.activities ?? []).length === 0 ? (
                <p className="muted">No activities yet.</p>
              ) : (
                <ul className="mini-list">
                  {[...next.activities]
                    .sort((a, b) => a.startTime.localeCompare(b.startTime))
                    .slice(0, 4)
                    .map((a) => (
                      <li key={a.id}>
                        <span className="mono muted">{time(a.startTime)}</span> {a.title}
                      </li>
                    ))}
                </ul>
              )}
            </>
          ) : (
            <p className="muted">Nothing planned yet.</p>
          )}
        </section>

        <section className="card">
          <div className="section-head">
            <h2>Who's going</h2>
            <Link to={`${base}/members`} className="small">
              Manage →
            </Link>
          </div>
          <div className="avatar-row">
            {members.map((m) => (
              <span key={m.userId} title={`${m.fullName} (${m.role.toLowerCase()})`}>
                <Avatar name={m.fullName} size={36} />
              </span>
            ))}
          </div>
        </section>
      </div>
    </div>
  )
}
