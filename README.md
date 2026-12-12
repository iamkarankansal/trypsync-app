# TripSync backend

Spring Boot 4.1 / Java 25 API for planning group trips: trips and members, invitations, itinerary,
expenses with splits, balances and settlements, documents and notifications.
The full API contract is in [API.md](API.md).

## Run locally

1. Start MySQL and Redis: `docker compose up -d mysql redis` (MySQL is on port 3307).
2. Copy `.env.example` to `.env`, set `DB_PASSWORD` and `JWT_SECRET` (`openssl rand -base64 48`).
3. Run the app with those variables, e.g. `DB_URL=jdbc:mysql://localhost:3307/tripsync_db ./mvnw spring-boot:run`,
   or everything in Docker with `docker compose up --build`.

Flyway creates and upgrades the schema on start (V1 to V8).

Optional pieces:
- **Email**: without `RESEND_API_KEY` invitations still work; the email is skipped and the accept link is logged.
- **Redis**: used to cache trip balances. If it goes down, requests fall back to the database.
  To run without it at all, set `CACHE_TYPE=none` and `REDIS_HEALTH_ENABLED=false`.
- **CORS**: `CORS_ALLOWED_ORIGINS` (default `http://localhost:3000,http://localhost:5173`).

## Tests

`./mvnw test` runs 34 tests (API flows through the real security chain plus unit tests) against an
in-memory H2 database with the real Flyway migrations. No MySQL, Redis or email key needed.
