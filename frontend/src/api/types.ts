// Types mirroring the Spring Boot DTOs. Dates are ISO strings
// (LocalDate "2026-05-01", LocalTime "09:30:00", LocalDateTime "2026-05-01T09:30:00").

export type Role = 'USER' | 'ADMIN'
export type AccountStatus = 'ACTIVE' | 'DISABLED'
export type TripMemberRole = 'OWNER' | 'EDITOR' | 'VIEWER'
export type TripStatus = 'PLANNED' | 'ACTIVE' | 'COMPLETED' | 'CANCELLED'
export type InvitationStatus = 'PENDING' | 'ACCEPTED' | 'REJECTED' | 'EXPIRED' | 'CANCELLED'
export type ExpenseCategory = 'ACCOMMODATION' | 'TRANSPORT' | 'FOOD' | 'ACTIVITIES' | 'SHOPPING' | 'OTHER'
export type NotificationType = 'INVITATION_RECEIVED' | 'INVITATION_ACCEPTED' | 'INVITATION_REJECTED' | string

export const EXPENSE_CATEGORIES: ExpenseCategory[] = [
  'ACCOMMODATION', 'TRANSPORT', 'FOOD', 'ACTIVITIES', 'SHOPPING', 'OTHER',
]
export const TRIP_STATUSES: TripStatus[] = ['PLANNED', 'ACTIVE', 'COMPLETED', 'CANCELLED']

export interface AuthResponse { accessToken: string; tokenType: string; expiresIn: number }
export interface LoginRequest { email: string; password: string }
export interface RegisterRequest { fullName: string; email: string; password: string }
export interface ChangePasswordRequest { currentPassword: string; newPassword: string }

export interface UserResponse {
  id: number; fullName: string; email: string; role: Role; status: AccountStatus
}
export interface UpdateUserRequest { fullName: string; email: string }

export interface TripResponse {
  id: number
  title: string
  description: string | null
  destination: string
  startDate: string
  endDate: string
  ownerId: number
  ownerName: string
  // Added by the backend update; optional so older servers still work.
  status?: TripStatus
  budget?: number | null
  myRole?: TripMemberRole
}
export interface TripRequest {
  title: string
  description?: string
  destination: string
  startDate: string
  endDate: string
  status?: TripStatus
  budget?: number | null
}
export interface TripMemberResponse {
  userId: number; fullName: string; email: string; role: TripMemberRole; joinedAt: string
}

export interface InvitationResponse {
  invitationId: number
  tripId: number
  inviteeEmail: string
  proposedRole: TripMemberRole
  status: InvitationStatus
  expiresAt: string
  tripTitle?: string
  invitedById?: number
  invitedByName?: string
  createdAt?: string
  emailSent?: boolean
}
export interface InviteMemberRequest { email: string; role: TripMemberRole }

export interface ActivityResponse {
  id: number
  title: string
  description: string | null
  location: string | null
  startTime: string
  endTime: string
  estimatedCost: number | null
  displayOrder: number | null
}
export interface ActivityRequest {
  title: string
  description?: string
  location?: string
  startTime: string
  endTime: string
  estimatedCost?: number | null
  displayOrder?: number | null
}
export interface ItineraryResponse {
  id: number; tripId: number; date: string; notes: string | null; activities: ActivityResponse[]
}
// Note: request field is `note`, response field is `notes` (as in the backend).
export interface ItineraryRequest { date: string; note?: string }

export interface ExpenseSplit { userId: number; fullName?: string; shareAmount: number }
export interface ExpenseResponse {
  id: number
  tripId: number
  title: string
  description: string | null
  category: ExpenseCategory
  amount: number
  expenseDate: string
  paidById: number
  paidByName: string
  splits: ExpenseSplit[]
  createdAt?: string
  updatedAt?: string
}
export interface ExpenseRequest {
  title: string
  description?: string
  category: ExpenseCategory
  amount: number
  expenseDate: string
  paidById?: number
  splits: { userId: number; shareAmount: number }[]
}
export interface MemberBalanceResponse {
  userId: number
  fullName: string
  totalPaid: number
  totalShare: number
  settlementsSent: number
  settlementsReceived: number
  netBalance: number
}

export interface SettlementResponse {
  id: number
  tripId: number
  payerId: number
  payerName: string
  payeeId: number
  payeeName: string
  amount: number
  note: string | null
  settledAt?: string
  createdAt: string
}
export interface SettlementSuggestion {
  fromUserId: number
  fromName: string
  toUserId: number
  toName: string
  amount: number
}
export interface SettlementRequest { payeeId: number; amount: number; note?: string }

export interface DocumentResponse {
  id: number
  tripId: number
  uploadedById: number
  originalFileName: string
  contentType: string
  fileSize: number
  createdAt: string
}

export interface NotificationResponse {
  id: number
  tripId: number | null
  tripTitle?: string | null
  type: NotificationType
  title: string
  message: string
  read: boolean
  createdAt: string
}

export interface ApiErrorResponse {
  timeStamp?: string
  status: number
  error?: string
  message?: string
  path?: string
  validationErrors?: Record<string, string> | null
}

// AI trip planner ("Plan with AI"). Destination and dates come from the trip.
export interface AiPlanRequest {
  budget?: number | null
  currency?: string
  travellers?: number
  origin?: string
  preferences?: string
}
export interface AiPlanActivity {
  title: string
  description: string | null
  location: string | null
  startTime: string
  endTime: string
  estimatedCost: number | null
  category: ExpenseCategory | null
}
export interface AiPlanDay { date: string; note: string | null; activities: AiPlanActivity[] }
export interface AiBudgetLine { category: ExpenseCategory; amount: number; note: string | null }
export interface AiPlanResponse {
  summary: string
  currency: string
  totalEstimatedCost: number
  withinBudget: boolean | null
  days: AiPlanDay[]
  budgetBreakdown: AiBudgetLine[]
  tips: string[]
  details: string
  model: string
}
export interface ApplyAiPlanRequest {
  days: AiPlanDay[]
  existingDays: 'SKIP' | 'REPLACE'
  budget?: number | null
}
export interface ApplyAiPlanResponse {
  daysCreated: number
  daysReplaced: number
  skippedDates: string[]
  activitiesCreated: number
  budgetUpdated: boolean
  itineraries: ItineraryResponse[]
}
