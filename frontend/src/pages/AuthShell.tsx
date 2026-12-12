import type { ReactNode } from 'react'

export default function AuthShell({ title, subtitle, children }: { title: string; subtitle: string; children: ReactNode }) {
  return (
    <div className="auth-page">
      <div className="auth-hero">
        <div className="brand brand-lg">
          <span className="brand-mark">🧭</span> TripSync
        </div>
        <p className="auth-tagline">Plan trips together. Share the itinerary, split the costs, keep every ticket in one place.</p>
        <ul className="auth-points">
          <li>🗓️ Day-by-day itineraries</li>
          <li>💸 Shared expenses and who-owes-whom</li>
          <li>📎 Tickets and bookings for the whole group</li>
        </ul>
      </div>
      <div className="auth-card">
        <h1>{title}</h1>
        <p className="muted">{subtitle}</p>
        {children}
      </div>
    </div>
  )
}
