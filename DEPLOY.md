# Deploying TripSync for free

All five parts run on free tiers. No credit card is needed for any of them (as of December 2026; free tiers change, so check each pricing page).

| Part | Service | Free limits that matter |
|---|---|---|
| React frontend | Render static site | Does not sleep. Counts toward Render's 5 GB/month bandwidth. |
| Spring Boot API | Render web service (Docker) | 512 MB RAM. Sleeps after 15 min idle, takes about a minute to wake. 750 instance-hours/month per workspace, shared with the planner. |
| AI planner | Render web service (Docker) | Same as above. |
| MySQL | TiDB Cloud Starter (MySQL-compatible) | 5 GiB storage and 50M Request Units/month per instance. TLS required. |
| LLM | Google Gemini API free tier (`gemini-3.5-flash-lite`) | Roughly 15 requests/min and 500/day per project; Google may use free-tier prompts to improve its products. |
| Redis (optional) | Upstash Redis | 500K commands/month, 256 MB. The app runs fine without it (`CACHE_TYPE=none`). |

Known trade-offs:

- **Cold starts:** the first request after 15 idle minutes takes about a minute. "Plan with AI" can wake both the API and the planner, so the first plan can take 2 to 3 minutes.
- **Uploaded documents are not kept:** Render's free disk is wiped on every deploy or restart. Everything else lives in TiDB.
- One AI plan makes several LLM calls, so the free Gemini quota allows a few dozen plans a day. The API limits each user to 5 plans an hour.

## 1. Database: TiDB Cloud

1. Sign up at [tidbcloud.com](https://tidbcloud.com) and create a **Starter** instance in the region closest to Render's (for Singapore: AWS `ap-southeast-1`).
2. Open **Connect**, generate a password, and note host, port (4000) and user (it looks like `xxxx.root`).
3. In the SQL editor run `CREATE DATABASE tripsync_db;`. Flyway creates the tables on the first start.
4. Your `DB_URL` is `jdbc:mysql://<host>:4000/tripsync_db?sslMode=VERIFY_IDENTITY`.

## 2. Gemini API key

Create a key at [aistudio.google.com/apikey](https://aistudio.google.com/apikey). Keep your Places, Tavily, OpenWeatherMap and ExchangeRate keys handy too.

## 3. Render (API, planner and frontend)

1. Push the repo to GitHub and sign up at [render.com](https://render.com) with GitHub.
2. **New > Blueprint**, pick this repo. Render reads [`render.yaml`](render.yaml) and asks for every value marked `sync: false`.
   For the URLs you don't know yet, enter a placeholder; you fix them in step 4.
3. `JWT_SECRET`: a base64 string of 32+ random bytes (see the README). `PLANNER_API_KEY` is generated and shared automatically.

## 4. Wire the URLs together

After the first deploy, Render shows a URL for each service. Set:

- `tripsync-api`: `PLANNER_URL` = planner URL, `APP_BASE_URL` and `CORS_ALLOWED_ORIGINS` = frontend URL
- `tripsync-web`: `VITE_API_BASE_URL` = API URL, then **Manual Deploy** (Vite bakes it in at build time)

Open the frontend URL, register, create a trip and try **Plan with AI**.

## Optional: Redis on Upstash

Create a Redis database at [upstash.com](https://upstash.com), then on `tripsync-api` set `CACHE_TYPE=redis`, `REDIS_HOST`, `REDIS_PORT`,
`REDIS_USERNAME=default`, `REDIS_PASSWORD`, `REDIS_SSL_ENABLED=true` and `REDIS_HEALTH_ENABLED=true`.

## Optional: email

Add a [Resend](https://resend.com) key as `RESEND_API_KEY`. Without it, invitations still work in the app; only the email is skipped.
