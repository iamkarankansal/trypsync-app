import { NavLink, Outlet, Link } from 'react-router-dom'
import { useQuery } from '@tanstack/react-query'
import { useAuth } from '../auth/AuthContext'
import { invitationsApi, notificationsApi } from '../api/endpoints'
import { Avatar } from './ui'

function useUnreadCount() {
  return useQuery({
    queryKey: ['notifications'],
    queryFn: notificationsApi.list,
    refetchInterval: 60_000,
    select: (list) => list.filter((n) => !n.read).length,
  })
}

export default function Layout() {
  const { user, email, logout, isAdmin } = useAuth()
  const unread = useUnreadCount().data ?? 0
  const pending = useQuery({
    queryKey: ['my-invitations'],
    queryFn: invitationsApi.mine,
    retry: false,
    refetchInterval: 120_000,
    select: (l) => l.filter((i) => i.status === 'PENDING').length,
  }).data ?? 0
  const name = user?.fullName ?? email ?? 'Me'

  return (
    <div className="app">
      <header className="topbar">
        <Link to="/trips" className="brand">
          <span className="brand-mark">🧭</span> TripSync
        </Link>
        <nav className="nav">
          <NavLink to="/trips">Trips</NavLink>
          <NavLink to="/invitations">
            Invitations {pending > 0 && <span className="count">{pending}</span>}
          </NavLink>
          <NavLink to="/notifications">
            Notifications {unread > 0 && <span className="count">{unread}</span>}
          </NavLink>
          {isAdmin && <NavLink to="/admin/users">Admin</NavLink>}
        </nav>
        <div className="topbar-right">
          <Link to="/account" className="me" title={email ?? ''}>
            <Avatar name={name} size={30} />
            <span className="me-name">{name}</span>
          </Link>
          <button className="btn btn-sm btn-ghost" onClick={() => logout()}>
            Sign out
          </button>
        </div>
      </header>
      <main className="container">
        <Outlet />
      </main>
    </div>
  )
}
