// Every backend call lives here, so endpoint changes are a one-file edit.
import { http, request } from './client'
import type * as T from './types'

const trip = (tripId: number) => `/api/trips/${tripId}`
const q = (token: string) => `token=${encodeURIComponent(token)}`

export const authApi = {
  login: (b: T.LoginRequest) => request<T.AuthResponse>('POST', '/auth/login', b, { auth: false }),
  register: (b: T.RegisterRequest) => request<T.UserResponse>('POST', '/auth/register', b, { auth: false }),
  changePassword: (b: T.ChangePasswordRequest) => http.patch('/auth/change-password', b),
  me: () => http.get<T.UserResponse>('/api/users/me'),
  updateMe: (fullName: string) => http.patch<T.UserResponse>('/api/users/me', { fullName }),
}

export const tripsApi = {
  list: () => http.get<T.TripResponse[]>('/api/trips'),
  get: (id: number) => http.get<T.TripResponse>(trip(id)),
  create: (b: T.TripRequest) => http.post<T.TripResponse>('/api/trips', b),
  update: (id: number, b: T.TripRequest) => http.patch<T.TripResponse>(trip(id), b),
  remove: (id: number) => http.del(trip(id)),
  members: (id: number) => http.get<T.TripMemberResponse[]>(`${trip(id)}/members`),
  updateMemberRole: (id: number, userId: number, role: T.TripMemberRole) =>
    http.patch<T.TripMemberResponse>(`${trip(id)}/members/${userId}/role`, { role }),
  // Owner removes a member, or a member passes their own id to leave.
  removeMember: (id: number, userId: number) => http.del(`${trip(id)}/members/${userId}`),
}

export const invitationsApi = {
  invite: (tripId: number, b: T.InviteMemberRequest) =>
    http.post<T.InvitationResponse>(`${trip(tripId)}/invitations`, b),
  // Owner: all invitations of a trip, and cancel one.
  forTrip: (tripId: number) => http.get<T.InvitationResponse[]>(`${trip(tripId)}/invitations`),
  cancel: (tripId: number, invitationId: number) =>
    request<T.InvitationResponse>('DELETE', `${trip(tripId)}/invitations/${invitationId}`),
  // Token from the email link (no tripId in the link).
  acceptByToken: (token: string) => http.post<T.InvitationResponse>(`/api/invitations/accept?${q(token)}`),
  rejectByToken: (token: string) => http.post<T.InvitationResponse>(`/api/invitations/reject?${q(token)}`),
  // In-app: my pending invitations.
  mine: () => http.get<T.InvitationResponse[]>('/api/invitations/me'),
  accept: (invitationId: number) => http.post<T.InvitationResponse>(`/api/invitations/${invitationId}/accept`),
  reject: (invitationId: number) => http.post<T.InvitationResponse>(`/api/invitations/${invitationId}/reject`),
}

export const itineraryApi = {
  list: (tripId: number) => http.get<T.ItineraryResponse[]>(`${trip(tripId)}/itineraries`),
  create: (tripId: number, b: T.ItineraryRequest) =>
    http.post<T.ItineraryResponse>(`${trip(tripId)}/itineraries`, b),
  update: (tripId: number, id: number, b: T.ItineraryRequest) =>
    http.put<T.ItineraryResponse>(`${trip(tripId)}/itineraries/${id}`, b),
  remove: (tripId: number, id: number) => http.del(`${trip(tripId)}/itineraries/${id}`),
  createActivity: (tripId: number, itId: number, b: T.ActivityRequest) =>
    http.post<T.ActivityResponse>(`${trip(tripId)}/itineraries/${itId}/activities`, b),
  updateActivity: (tripId: number, itId: number, id: number, b: T.ActivityRequest) =>
    http.put<T.ActivityResponse>(`${trip(tripId)}/itineraries/${itId}/activities/${id}`, b),
  removeActivity: (tripId: number, itId: number, id: number) =>
    http.del(`${trip(tripId)}/itineraries/${itId}/activities/${id}`),
}

export const aiPlannerApi = {
  preview: (tripId: number, b: T.AiPlanRequest) => http.post<T.AiPlanResponse>(`${trip(tripId)}/ai-plan`, b),
  apply: (tripId: number, b: T.ApplyAiPlanRequest) =>
    http.post<T.ApplyAiPlanResponse>(`${trip(tripId)}/ai-plan/apply`, b),
}

export const expensesApi = {
  list: (tripId: number) => http.get<T.ExpenseResponse[]>(`${trip(tripId)}/expenses`),
  create: (tripId: number, b: T.ExpenseRequest) => http.post<T.ExpenseResponse>(`${trip(tripId)}/expenses`, b),
  update: (tripId: number, id: number, b: T.ExpenseRequest) =>
    http.put<T.ExpenseResponse>(`${trip(tripId)}/expenses/${id}`, b),
  remove: (tripId: number, id: number) => http.del(`${trip(tripId)}/expenses/${id}`),
  balances: (tripId: number) => http.get<T.MemberBalanceResponse[]>(`${trip(tripId)}/balances`),
  settleUp: (tripId: number) => http.get<T.SettlementSuggestion[]>(`${trip(tripId)}/balances/settle-up`),
}

export const settlementsApi = {
  list: (tripId: number) => http.get<T.SettlementResponse[]>(`${trip(tripId)}/settlements`),
  create: (tripId: number, b: T.SettlementRequest) =>
    http.post<T.SettlementResponse>(`${trip(tripId)}/settlements`, b),
  remove: (tripId: number, id: number) => http.del(`${trip(tripId)}/settlements/${id}`),
}

export const documentsApi = {
  list: (tripId: number) => http.get<T.DocumentResponse[]>(`${trip(tripId)}/documents`),
  upload: (tripId: number, file: File) => {
    const fd = new FormData()
    fd.append('file', file)
    return http.post<T.DocumentResponse>(`${trip(tripId)}/documents`, fd)
  },
  // Downloads need the auth header, so fetch as a blob and save it.
  download: async (tripId: number, doc: T.DocumentResponse) => {
    const res = await request<Response>('GET', `${trip(tripId)}/documents/${doc.id}/download`, undefined, { raw: true })
    const blob = await res.blob()
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = doc.originalFileName
    a.click()
    setTimeout(() => URL.revokeObjectURL(url), 1000)
  },
  remove: (tripId: number, id: number) => http.del(`${trip(tripId)}/documents/${id}`),
}

export const notificationsApi = {
  list: () => http.get<T.NotificationResponse[]>('/api/notifications'),
  unreadCount: () => http.get<{ unread: number }>('/api/notifications/unread-count'),
  markRead: (id: number) => http.patch<T.NotificationResponse>(`/api/notifications/${id}/read`),
  markAllRead: () => http.patch('/api/notifications/read-all'),
}

export const adminApi = {
  users: () => http.get<T.UserResponse[]>('/api/admin/users'),
  updateUser: (id: number, b: T.UpdateUserRequest) => http.patch<T.UserResponse>(`/api/admin/users/${id}`, b),
  setStatus: (id: number, status: T.AccountStatus) =>
    http.patch<T.UserResponse>(`/api/admin/users/${id}/status`, { status }),
  resetPassword: (id: number, newPassword: string) =>
    http.patch(`/api/admin/users/${id}/reset-password`, { newPassword }),
  remove: (id: number) => http.del(`/api/admin/users/${id}`),
}
