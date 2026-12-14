# TripSync

TripSync is a full-stack app for planning group trips. One person creates a trip, invites friends by email, and
the group plans the itinerary, logs shared expenses, sees who owes whom, settles up, and keeps trip documents in one place.
An AI agent can draft the whole day-by-day itinerary and budget for you.

**Backend:** Spring Boot REST API · **Frontend:** React single-page app ·
**AI planner:** Python agent service in [`planner-agent/`](planner-agent) (FastAPI, LangGraph, OpenAI or Gemini)

![Trip overview](frontend/docs/3-overview.png)

## Features

- **Accounts and security:** register and log in with JWT tokens, change your password and edit your profile.
  Admins get a separate user-management area.
- **Trips and roles:** create trips with dates, destination and budget. Members are **Owner**, **Editor** or **Viewer**,
  and the API checks the role on every action.
- **Invitations:** invite people by email (sent through Resend) with a 48-hour link. They can accept or decline
  from the email or from their invitations page.
- **Itinerary:** plan the trip day by day, with activities, times, locations and estimated costs.
- **Plan with AI:** give a budget, group size and preferences, and an AI agent (LangGraph + OpenAI or Gemini, with live
  weather, Google Places/Tavily search and currency tools) returns a structured day-by-day plan with times, costs and
  a budget breakdown. You review it, pick the days to keep and save them to the itinerary in one click.
  The backend calls the agent over HTTP with a shared key, time-outs and a per-user hourly limit.
- **Expense splitting:** add expenses with a category and choose who paid. Split them equally or with custom amounts,
  then edit or delete them later.
- **Balances and settle-up:** see each member's balance and get suggested payments ("A pays B ₹X") that settle the
  group in as few transfers as possible. Recorded payments update the balances.
- **Documents:** upload tickets, bookings and IDs (up to 10 MB each), and download or delete them later.
- **Notifications:** members are notified about new expenses, payments, itinerary changes and member changes,
  and an unread badge shows in the top bar.
- **Clean API:** consistent JSON errors (400/401/403/404/409), validation messages and Swagger UI docs.
  Balances are cached in Redis, and the app falls back to the database if Redis is down.

## Tech stack

| Layer | Tech |
|---|---|
| Backend | Java 25, Spring Boot 4.1, Spring Security (JWT with jjwt), Spring Data JPA / Hibernate |
| Database | MySQL 8.4 with Flyway migrations (V1 to V8) |
| Cache | Redis 7 (Spring Cache) |
| Email | Resend API (optional) |
| API docs | springdoc OpenAPI / Swagger UI |
| Frontend | React 19, TypeScript, Vite, React Router, TanStack Query, plain CSS (light and dark mode) |
| AI planner | Python 3.11, FastAPI, LangGraph ReAct agent, OpenAI or Gemini (structured output), separate service |
| Testing | JUnit 5, Spring Boot Test, MockMvc, H2 (44 tests); pytest for the agent |
| DevOps | Docker, Docker Compose, nginx (frontend image) |

## Screenshots

| Expenses | Balances and settle-up |
|---|---|
| ![Expenses](frontend/docs/5-expenses.png) | ![Balances](frontend/docs/6-balances.png) |
| **Plan with AI: preview** | **Saved to the itinerary** |
| ![AI plan preview](frontend/docs/7-ai-plan-preview.png) | ![AI plan applied](frontend/docs/8-ai-plan-applied.png) |

## Project structure

```
tripsync/
├── src/main/java/com/tripsync/
│   ├── auth/          JWT login, security config, filters
│   ├── user/          users, profile, admin
│   ├── trip/          trips, members, roles
│   ├── invitation/    email invitations
│   ├── itinerary/     days and activities
│   ├── expense/       expenses, splits, balances, settle-up
│   ├── settlement/    recorded payments
│   ├── document/      file uploads
│   ├── notification/  in-app notifications
│   ├── planner/       "Plan with AI": agent client, preview and apply
│   └── common/, config/
├── src/main/resources/db/migration/   Flyway SQL (V1 to V8)
├── src/test/                          API and unit tests
├── frontend/                          React + Vite app
├── planner-agent/                     AI trip planner service (Python, FastAPI, LangGraph, OpenAI or Gemini)
├── docker-compose.yml                 MySQL, Redis, the backend and (profile "ai") the AI planner
└── API.md                             full API reference
```

## Run it locally (Windows PowerShell)

### Prerequisites

- [Docker Desktop](https://www.docker.com/products/docker-desktop/)
- JDK 25 (only needed for Option B, running the backend outside Docker)
- Node.js 22 or newer (for the frontend)

### 1. Create `.env`

```powershell
Copy-Item .env.example .env
```

Open `.env` and set at least these two values:

- `DB_PASSWORD`: any password. MySQL is created with it.
- `JWT_SECRET`: a base64 string of 32 or more random bytes. You can generate one in PowerShell:

  ```powershell
  $bytes = New-Object byte[] 48
  [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
  [Convert]::ToBase64String($bytes)
  ```

Also set `APP_BASE_URL=http://localhost:3000` so that invitation links open the frontend.

### 2. Start the backend

**Option A: everything in Docker (easiest)**

```powershell
docker compose up --build
```

This starts MySQL, Redis and the API at `http://localhost:8080`. Flyway creates the tables on the first start.

**Option B: database in Docker, API from your machine**

```powershell
docker compose up -d mysql redis
.\mvnw.cmd spring-boot:run
```

The app reads the root `.env` by itself (`spring.config.import` in `application.properties`), and by default it
connects to the compose MySQL on `localhost:3307`. Real environment variables still override `.env`.

Once the API is running, Swagger UI is at http://localhost:8080/swagger-ui.html.

### 3. Start the frontend

In a second terminal:

```powershell
cd frontend
npm install
npm run dev
```

Open http://localhost:3000, register an account and create your first trip. The dev server forwards `/api` and `/auth`
calls to `http://localhost:8080`. To use a different address, set `VITE_BACKEND_URL` in `frontend/.env`.

### Plan with AI (optional)

The AI planner is a separate Python service in `planner-agent/` (see [its README](planner-agent/README.md)).
The backend talks to it only over HTTP (`POST /plan`), so either side can be changed, scaled or deployed on its own.
It reads the same root `.env`: fill in `OPENAI_API_KEY`, the tool keys and `PLANNER_API_KEY` (any long random string). Then either:

- **Docker:** from the repo root, run `docker compose --profile ai up -d --build`. The backend reaches the agent at `http://planner:8000`.
- **Local:** in `planner-agent`, run `pip install -r requirements.txt` then `uvicorn main:app --port 8000`,
  and set `PLANNER_URL=http://localhost:8000` in `.env`.

Open a trip, go to **Itinerary** and click **✨ Plan with AI**. Planning takes about a minute. If `PLANNER_URL` is empty,
the button returns a clear "not configured" error and the rest of the app works as before.

### Optional settings

- **Email:** if `RESEND_API_KEY` is empty, invitations still work. No email is sent, and the accept link is printed in the backend log.
- **Without Redis:** set `CACHE_TYPE=none` and `REDIS_HEALTH_ENABLED=false`.
- **First admin:** set `ADMIN_BOOTSTRAP_ENABLED=true` with `ADMIN_BOOTSTRAP_EMAIL` and `ADMIN_BOOTSTRAP_PASSWORD`.

## Tests

```powershell
.\mvnw.cmd test
```

This runs 44 tests: API flows through the real security chain, plus unit tests for the settle-up logic,
the AI planner client (against a local HTTP stub) and its rate limit. The agent itself is mocked, so no LLM key is needed.
They use an in-memory H2 database with the real Flyway migrations, so you don't need MySQL, Redis or an email key.

## Deploy

The whole stack runs on free tiers (Render, TiDB Cloud, Gemini, optional Upstash). See [DEPLOY.md](DEPLOY.md).

## API

Every endpoint, with its request and response shapes and error codes, is documented in [API.md](API.md).
