import { Navigate, Route, Routes, useLocation } from 'react-router-dom'
import type { ReactNode } from 'react'
import { useAuth } from './auth/AuthContext'
import Layout from './components/Layout'
import LoginPage from './pages/LoginPage'
import RegisterPage from './pages/RegisterPage'
import TripsPage from './pages/TripsPage'
import TripPage from './pages/trip/TripPage'
import InvitationsPage from './pages/InvitationsPage'
import AcceptInvitationPage from './pages/AcceptInvitationPage'
import NotificationsPage from './pages/NotificationsPage'
import AccountPage from './pages/AccountPage'
import AdminUsersPage from './pages/AdminUsersPage'

function RequireAuth({ children }: { children: ReactNode }) {
  const { token } = useAuth()
  const loc = useLocation()
  if (!token) return <Navigate to="/login" replace state={{ from: loc.pathname + loc.search }} />
  return <>{children}</>
}

export default function App() {
  return (
    <Routes>
      <Route path="/login" element={<LoginPage />} />
      <Route path="/register" element={<RegisterPage />} />
      <Route
        element={
          <RequireAuth>
            <Layout />
          </RequireAuth>
        }
      >
        <Route path="/" element={<Navigate to="/trips" replace />} />
        <Route path="/trips" element={<TripsPage />} />
        <Route path="/trips/:tripId/*" element={<TripPage />} />
        <Route path="/invitations" element={<InvitationsPage />} />
        {/* Link in invitation emails: {APP_BASE_URL}/invitations/accept?token=... */}
        <Route path="/invitations/accept" element={<AcceptInvitationPage />} />
        <Route path="/notifications" element={<NotificationsPage />} />
        <Route path="/account" element={<AccountPage />} />
        <Route path="/admin/users" element={<AdminUsersPage />} />
      </Route>
      <Route path="*" element={<Navigate to="/trips" replace />} />
    </Routes>
  )
}
