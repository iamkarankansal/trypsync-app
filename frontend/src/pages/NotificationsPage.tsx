import { Link } from 'react-router-dom'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { notificationsApi } from '../api/endpoints'
import type { NotificationResponse } from '../api/types'
import { dateTime } from '../lib/format'
import { Empty, ErrorBox, Spinner } from '../components/ui'

const icon = (t: string) =>
  t === 'INVITATION_RECEIVED' ? '✉️' : t === 'INVITATION_ACCEPTED' ? '✅' : t === 'INVITATION_REJECTED' ? '🚫' : t.startsWith('EXPENSE') ? '💸' : t.startsWith('SETTLEMENT') ? '🤝' : t.startsWith('DOCUMENT') ? '📎' : '🔔'

export default function NotificationsPage() {
  const qc = useQueryClient()
  const list = useQuery({ queryKey: ['notifications'], queryFn: notificationsApi.list })
  const refresh = () => qc.invalidateQueries({ queryKey: ['notifications'] })

  const markRead = useMutation({ mutationFn: notificationsApi.markRead, onSuccess: refresh })
  const markAll = useMutation({
    // Falls back to marking one by one if /read-all isn't available.
    mutationFn: async (items: NotificationResponse[]) => {
      try {
        await notificationsApi.markAllRead()
      } catch {
        await Promise.all(items.filter((n) => !n.read).map((n) => notificationsApi.markRead(n.id)))
      }
    },
    onSuccess: refresh,
  })

  const items = [...(list.data ?? [])].sort((a, b) => b.createdAt.localeCompare(a.createdAt))
  const unread = items.filter((n) => !n.read).length

  return (
    <>
      <div className="page-head">
        <div>
          <h1>Notifications</h1>
          <p className="muted">{unread ? `${unread} unread` : 'All caught up'}</p>
        </div>
        {unread > 0 && (
          <button className="btn btn-ghost" disabled={markAll.isPending} onClick={() => markAll.mutate(items)}>
            Mark all as read
          </button>
        )}
      </div>
      {list.isLoading ? (
        <Spinner />
      ) : list.error ? (
        <ErrorBox error={list.error} onRetry={() => list.refetch()} />
      ) : items.length === 0 ? (
        <Empty icon="🔔" title="No notifications yet" />
      ) : (
        <ul className="card list">
          {items.map((n) => (
            <li key={n.id} className={`list-row notif ${n.read ? '' : 'unread'}`}>
              <span className="notif-icon">{icon(n.type)}</span>
              <div className="grow">
                <div className="strong">{n.title}</div>
                <div className="muted">{n.message}</div>
                {n.tripTitle && <div className="muted small">🧳 {n.tripTitle}</div>}
                <div className="muted small">
                  {dateTime(n.createdAt)}
                  {n.type === 'INVITATION_RECEIVED' ? (
                    <>
                      {' · '}
                      <Link to="/invitations">View invitation</Link>
                    </>
                  ) : n.tripId ? (
                    <>
                      {' · '}
                      <Link to={`/trips/${n.tripId}`}>Open trip</Link>
                    </>
                  ) : null}
                </div>
              </div>
              {!n.read && (
                <button className="btn btn-sm btn-ghost" onClick={() => markRead.mutate(n.id)}>
                  Mark read
                </button>
              )}
            </li>
          ))}
        </ul>
      )}
    </>
  )
}
