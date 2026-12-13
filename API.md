# TripSync API contract

Base URL: `http://localhost:8080`. All bodies are JSON. Dates are `YYYY-MM-DD`, times `HH:mm[:ss]`,
timestamps ISO `YYYY-MM-DDTHH:mm:ss.ffffff` (server local time, no zone). Money is a JSON number with up to 2 decimals.
Interactive docs: `/swagger-ui.html` (OpenAPI JSON at `/v3/api-docs`).

## Auth

Send `Authorization: Bearer <accessToken>` on every request except login and register.
Tokens last 1 hour (`expiresIn` is in seconds). There is no refresh endpoint: on 401, send the user to login.

| Method | Path | Body | Response |
|---|---|---|---|
| POST | `/auth/register` | `{fullName, email, password(8-72)}` | 201 `UserResponse` (email stored lowercase) |
| POST | `/auth/login` | `{email, password}` | 200 `{accessToken, tokenType:"Bearer", expiresIn}`; 401 on bad credentials |
| PATCH | `/auth/change-password` | `{currentPassword, newPassword}` | 204 (needs token) |
| GET | `/api/users/me` | | 200 `UserResponse` |
| PATCH | `/api/users/me` | `{fullName}` | 200 `UserResponse` |

`UserResponse = {id, fullName, email, role: USER|ADMIN, status: ACTIVE|DISABLED}`

## Errors

Every error has this body:

```json
{"timeStamp":"...","status":400,"error":"Bad Request","message":"Split total must equal expense amount",
 "path":"/api/trips/1/expenses","validationErrors":{"title":"must not be blank"}}
```

`validationErrors` is filled only for field validation failures. Status codes:
400 invalid input or business rule, 401 missing/invalid/expired token or bad login, 403 not allowed,
404 not found, 409 conflict (duplicate, already processed, data still referenced), 410 invitation expired,
413 file too large, 500 unexpected.

## Roles inside a trip

| Role | Can |
|---|---|
| OWNER | everything: edit/delete trip, invite, cancel invitations, change roles, remove members |
| EDITOR | edit itinerary and activities, edit/delete any expense |
| VIEWER | read everything, add expenses, edit/delete expenses they paid, record settlements, leave the trip |

`TripResponse.myRole` tells the frontend which of these the current user has.

## Trips and members

| Method | Path | Body | Response |
|---|---|---|---|
| POST | `/api/trips` | `CreateTrip` | 201 `TripResponse` |
| GET | `/api/trips` | | 200 `TripResponse[]` (my trips, by start date) |
| GET | `/api/trips/{tripId}` | | 200 `TripResponse` |
| PATCH | `/api/trips/{tripId}` | `UpdateTrip` (owner) | 200 `TripResponse` |
| DELETE | `/api/trips/{tripId}` | (owner) | 204, deletes everything in the trip |
| GET | `/api/trips/{tripId}/members` | | 200 `TripMemberResponse[]` |
| PATCH | `/api/trips/{tripId}/members/{userId}/role` | `{role: EDITOR\|VIEWER}` (owner) | 200 `TripMemberResponse` |
| DELETE | `/api/trips/{tripId}/members/{userId}` | owner removes, or a member removes themselves (leave) | 204 |

- `CreateTrip = {title, description?, destination(max 150), startDate, endDate, budget?}`
- `UpdateTrip = {title, description?, destination, startDate, endDate, budget?, status?}`; null budget/status keep the current value
- `TripResponse = {id, title, description, destination, startDate, endDate, ownerId, ownerName, status: PLANNED|ACTIVE|COMPLETED|CANCELLED, budget, myRole: OWNER|EDITOR|VIEWER}`
- `TripMemberResponse = {userId, fullName, email, role, joinedAt}`

## Invitations

Owner side:

| Method | Path | Body | Response |
|---|---|---|---|
| POST | `/api/trips/{tripId}/invitations` | `{email, role: EDITOR\|VIEWER}` | 201 `InvitationResponse` with `emailSent` |
| GET | `/api/trips/{tripId}/invitations` | | 200 `InvitationResponse[]` (all statuses) |
| DELETE | `/api/trips/{tripId}/invitations/{invitationId}` | | 200 `InvitationResponse` (status CANCELLED) |

Invitee side (the email link is `{APP_BASE_URL}/invitations/accept?token=...`, no trip id):

| Method | Path | Response |
|---|---|---|
| GET | `/api/invitations/me` | 200 pending, unexpired invitations for my email |
| POST | `/api/invitations/accept?token=...` | 200 `InvitationResponse` (ACCEPTED); I become a member |
| POST | `/api/invitations/reject?token=...` | 200 (REJECTED) |
| POST | `/api/invitations/{invitationId}/accept` | 200, for the in-app list |
| POST | `/api/invitations/{invitationId}/reject` | 200 |
| POST | `/api/trips/{tripId}/invitations/accept?token=...` | 200; 400 if the token belongs to another trip (old route, still supported) |
| POST | `/api/trips/{tripId}/invitations/reject?token=...` | same |

The logged-in user's email must match the invited email (403 otherwise). 409 if already processed, 410 if expired.

`InvitationResponse = {invitationId, tripId, tripTitle, inviteeEmail, invitedById, invitedByName, proposedRole, status: PENDING|ACCEPTED|REJECTED|EXPIRED|CANCELLED, expiresAt, createdAt, emailSent}`.
`emailSent` is true/false on create only (false when `RESEND_API_KEY` is not set or sending failed; the accept link is then in the server log), null elsewhere.

## Itinerary

| Method | Path | Body | Response |
|---|---|---|---|
| POST | `/api/trips/{tripId}/itineraries` | `{date, note?}` (owner/editor) | 201 `ItineraryResponse` |
| GET | `/api/trips/{tripId}/itineraries` | | 200 `ItineraryResponse[]` by date |
| GET | `/api/trips/{tripId}/itineraries/{itineraryId}` | | 200 |
| PUT | `/api/trips/{tripId}/itineraries/{itineraryId}` | `{date, note?}` | 200 |
| DELETE | `/api/trips/{tripId}/itineraries/{itineraryId}` | | 204 (its activities are deleted too) |
| POST | `/api/trips/{tripId}/itineraries/{itineraryId}/activities` | `Activity` | 201 `ActivityResponse` |
| GET | `/api/trips/{tripId}/itineraries/{itineraryId}/activities` | | 200 `ActivityResponse[]` by displayOrder |
| PUT | `/api/trips/{tripId}/itineraries/{itineraryId}/activities/{activityId}` | `Activity` | 200 |
| DELETE | `/api/trips/{tripId}/itineraries/{itineraryId}/activities/{activityId}` | | 204 |

- One itinerary per date, and the date must be within the trip dates (400), duplicates 409.
- Note the request field is `note` but the response field is `notes`.
- `Activity = {title, description?(1000), location?(200), startTime, endTime (after start), estimatedCost?, displayOrder? (default 0)}`
- `ItineraryResponse = {id, tripId, date, notes, activities: ActivityResponse[]}`
- `ActivityResponse = {id, title, description, location, startTime, endTime, estimatedCost, displayOrder}`

## Plan with AI

| Method | Path | Body | Response |
|---|---|---|---|
| POST | `/api/trips/{tripId}/ai-plan` | `AiPlanRequest` (owner/editor; body optional) | 200 `AiPlanResponse` (preview, nothing saved) |
| POST | `/api/trips/{tripId}/ai-plan/apply` | `ApplyAiPlanRequest` (owner/editor) | 200 `ApplyAiPlanResponse` |

- Destination and dates come from the trip. Trips longer than 30 days get 400.
- `AiPlanRequest = {budget?>0 (defaults to the trip budget), currency? (3 letters, default INR), travellers? 1..50 (default 1), origin?(200), preferences?(1000)}`
- `AiPlanResponse = {summary, currency, totalEstimatedCost, withinBudget, days: AiPlanDay[], budgetBreakdown: [{category, amount, note}], tips: string[], details (agent's markdown), model}`
- `AiPlanDay = {date, note?, activities: [{title, description?, location?, startTime, endTime, estimatedCost?, category?}]}`; `category` uses the expense categories.
- `ApplyAiPlanRequest = {days: AiPlanDay[] (1..31, usually the preview minus days you dropped), existingDays?: SKIP (default) | REPLACE, budget?}`.
  Days must be inside the trip and unique, and every activity must end after it starts (400). `budget` also sets the trip budget and is owner-only (403).
- `ApplyAiPlanResponse = {daysCreated, daysReplaced, skippedDates, activitiesCreated, budgetUpdated, itineraries: ItineraryResponse[]}`
- Members get one `ITINERARY_UPDATED` notification per apply.
- Errors: 503 when the planner is not configured (`PLANNER_URL` empty) or not reachable, 504 when it times out
  (`PLANNER_TIMEOUT_SECONDS`, default 180), 502 when it fails, 429 after `PLANNER_MAX_REQUESTS_PER_HOUR` (default 10) previews per user per hour.
- The backend calls the agent's `POST /plan` with header `X-Agent-Key: $PLANNER_API_KEY`.

## Expenses, balances and settlements

| Method | Path | Body | Response |
|---|---|---|---|
| POST | `/api/trips/{tripId}/expenses` | `ExpenseRequest` | 201 `ExpenseResponse` |
| GET | `/api/trips/{tripId}/expenses` | | 200 `ExpenseResponse[]` newest date first |
| GET | `/api/trips/{tripId}/expenses/{expenseId}` | | 200 |
| PUT | `/api/trips/{tripId}/expenses/{expenseId}` | `ExpenseRequest` (replaces splits) | 200 |
| DELETE | `/api/trips/{tripId}/expenses/{expenseId}` | | 204 |
| GET | `/api/trips/{tripId}/balances` | | 200 `MemberBalance[]` |
| GET | `/api/trips/{tripId}/balances/settle-up` | | 200 `SettlementSuggestion[]` |
| POST | `/api/trips/{tripId}/settlements` | `{payeeId, amount, note?}` | 201 `SettlementResponse` (I am the payer) |
| GET | `/api/trips/{tripId}/settlements` | | 200 `SettlementResponse[]` newest first |
| DELETE | `/api/trips/{tripId}/settlements/{settlementId}` | payer, payee or owner | 204 |

- `ExpenseRequest = {title, description?, category: ACCOMMODATION|TRANSPORT|FOOD|ACTIVITIES|SHOPPING|OTHER, amount>0, expenseDate, paidById? (defaults to me; must be a member), splits: [{userId, shareAmount>=0}]}`.
  Split users must be members, no duplicates, and shares must add up exactly to `amount` (400 otherwise).
- `ExpenseResponse = {id, tripId, title, description, category, amount, expenseDate, paidById, paidByName, splits: [{userId, fullName, shareAmount}], createdAt, updatedAt}`
- `MemberBalance = {userId, fullName, totalPaid, totalShare, settlementsSent, settlementsReceived, netBalance}`;
  `netBalance = totalPaid - totalShare + settlementsSent - settlementsReceived`. Positive means the member is owed money, negative means they owe.
- `SettlementSuggestion = {fromUserId, fromName, toUserId, toName, amount}`: "from" should pay "to". Empty list when settled.
- `SettlementResponse = {id, tripId, payerId, payerName, payeeId, payeeName, amount, note, settledAt, createdAt}`

Balances are cached in Redis per trip and refreshed on every expense, settlement or membership change.

## Documents

| Method | Path | Body | Response |
|---|---|---|---|
| POST | `/api/trips/{tripId}/documents` | multipart field `file` (pdf, jpeg, png, webp, txt, doc, docx; max 10 MB) | 201 `DocumentResponse` |
| GET | `/api/trips/{tripId}/documents` | | 200 `DocumentResponse[]` |
| GET | `/api/trips/{tripId}/documents/{documentId}/download` | | 200 file (Content-Disposition attachment) |
| DELETE | `/api/trips/{tripId}/documents/{documentId}` | owner or uploader | 204 |

`DocumentResponse = {id, tripId, uploadedById, originalFileName, contentType, fileSize, createdAt}`.
Downloads need the bearer header, so fetch as a blob instead of a plain link.

## Notifications

| Method | Path | Response |
|---|---|---|
| GET | `/api/notifications` | 200 `NotificationResponse[]` newest first |
| GET | `/api/notifications/unread-count` | 200 `{unread}` |
| PATCH | `/api/notifications/{id}/read` | 200 `NotificationResponse` |
| PATCH | `/api/notifications/read-all` | 200 `{unread: 0}` |

`NotificationResponse = {id, tripId, tripTitle, type, title, message, read, createdAt}`.
Types: `INVITATION_RECEIVED, INVITATION_ACCEPTED, INVITATION_REJECTED, EXPENSE_ADDED, EXPENSE_UPDATED, EXPENSE_DELETED, SETTLEMENT_RECORDED, SETTLEMENT_DELETED, ITINERARY_UPDATED, MEMBER_REMOVED`.
The person who made a change is never notified about it.

## Admin (role ADMIN only)

`GET /api/admin/users`, `GET /api/admin/users/{id}`, `PATCH /api/admin/users/{id}` `{fullName, email}`,
`PATCH /api/admin/users/{id}/status` `{status}`, `PATCH /api/admin/users/{id}/reset-password` `{newPassword}`,
`DELETE /api/admin/users/{id}` (409 if the user still owns data). Create the first admin with `ADMIN_BOOTSTRAP_*`.

## Changes from the original code

- Settlements moved from `POST /api/trips/{id}/settlements/settlements` to `POST /api/trips/{id}/settlements`; added list and delete.
- Expense create now returns 201 with the `ExpenseResponse` body (was empty); added list, get, edit, delete, settle-up.
- Itinerary and activity create return 201 (were 200).
- No token now gives 401 JSON (was 403). Login failure body is an `ApiErrorResponse` (was plain text).
- `IllegalArgumentException`, not-found and integrity errors return 400/404/409 (were 500).
- `/api/admin/**` is now really admin-only (method security was not enabled, so any user could call it).
- `/auth/change-password` now requires a token (it was public and crashed with 500).
- VIEWERs can no longer create or edit itinerary items; any member can now read a single itinerary.
- `TripResponse` gained `status`, `budget`, `myRole`; `InvitationResponse` gained `tripTitle`, `invitedById`, `invitedByName`, `createdAt`, `emailSent`; `NotificationResponse` gained `tripTitle`.
- New: `/api/users/me`, `/api/invitations/*`, notification unread count and read-all, CORS.
- New: `/api/trips/{id}/ai-plan` and `/ai-plan/apply` (Plan with AI).
