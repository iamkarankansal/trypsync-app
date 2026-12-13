# TripSync frontend

React + TypeScript + Vite single-page app for the TripSync Spring Boot API.

## Run it

```bash
npm install
npm run dev          # http://localhost:3000
```

The backend must be running on `http://localhost:8080` (change with `VITE_BACKEND_URL` in `.env`, see `.env.example`).
In dev, Vite proxies `/api` and `/auth` to the backend, so CORS is not needed.
Port 3000 matches the backend's default `APP_BASE_URL`, so the link in invitation emails
(`/invitations/accept?token=…`) opens this app.

```bash
npm run build        # type check + production build into dist/
npm run preview      # serve dist/ on :3000 with the same proxy
```

### Docker

`Dockerfile` builds the app and serves it with nginx, proxying `/api` and `/auth` to a service named `app`
on port 8080 (the backend service in `../docker-compose.yml`). To run it alongside the backend,
add this to that compose file (the path is relative to the `tripsync` root folder):

```yaml
  web:
    build: ./frontend
    ports:
      - "3000:80"
    depends_on:
      - app
```

## What's in it

| Area | Screens |
| --- | --- |
| Auth | Sign in, register (auto sign-in), edit name, change password, auto sign-out when the 1-hour JWT expires |
| Trips | List with upcoming/past filter, create, edit (owner), delete (owner), overview dashboard |
| Members | List, change role / remove (owner), invite by email and cancel pending invites (owner), leave trip |
| Invitations | Pending invitations with accept/decline, email-link landing page, paste-a-link fallback |
| Itinerary | Days with notes, activities with times, location, estimated cost (owner/editor); ✨ Plan with AI: generate, review and apply a day-by-day plan with a budget breakdown |
| Expenses | List with category filter and totals, budget bar, add/edit/delete, choose who paid, equal or custom splits |
| Balances | Per-member balance table, suggested "who pays whom", record a payment, payment history with delete |
| Documents | Drag-and-drop upload (10 MB limit), download, delete (owner or uploader) |
| Notifications | List, mark read, mark all read, unread badge in the top bar |
| Admin | User list with search, edit, reset password, enable/disable, delete (ADMIN role only) |

## Code layout

```
src/
  api/client.ts      fetch wrapper: JWT header, error parsing, 401 → sign out
  api/endpoints.ts   every backend endpoint in one file
  api/types.ts       TypeScript copies of the backend DTOs
  auth/              AuthContext (token, current user), JWT decode
  components/        Layout (top bar) and small UI kit
  pages/             top-level screens
  pages/trip/        trip tabs (overview, itinerary, expenses, balances, documents, members) and AiPlanDialog
  lib/format.ts      money/date formatting, equal-split helper
```

Data fetching uses TanStack Query; routing uses React Router. No UI library, plain CSS in `src/index.css`
(light and dark mode).

## Backend contract

Built against `../API.md` (the completed backend). Extras it uses beyond the original code:
`/api/users/me` (GET/PATCH), expense list/edit/delete with `paidById`, `/balances/settle-up`,
settlement list/delete, owner invitation list/cancel, `/api/invitations/me` and tripless accept/reject by token,
leaving a trip, notifications `read-all`. On an older backend those screens show a note or fall back
(settle-up is computed locally, read-all marks one by one).

Amounts are shown without a currency symbol because the backend does not store a currency.
