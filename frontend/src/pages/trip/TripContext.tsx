import { createContext, useContext } from 'react'
import type { TripMemberResponse, TripMemberRole, TripResponse } from '../../api/types'

export interface TripCtx {
  trip: TripResponse
  members: TripMemberResponse[]
  me: TripMemberResponse | undefined
  myRole: TripMemberRole | undefined
  isOwner: boolean
  canEdit: boolean // OWNER or EDITOR
  memberName: (userId: number) => string
}

export const TripContext = createContext<TripCtx | null>(null)

export function useTrip() {
  const c = useContext(TripContext)
  if (!c) throw new Error('useTrip outside TripPage')
  return c
}
