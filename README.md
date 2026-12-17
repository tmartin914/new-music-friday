# New Music Friday

Weekly email of new releases (and nearby shows) from the Spotify artists you follow. See [DESIGN.md](DESIGN.md).

- `api/`: Spring Boot 4 / Java 25, Postgres, Flyway, Auth0 JWT resource server
- `web/`: React + Vite, Auth0 React SDK
- `auth0/`: Auth0 Action source

## Known Limitations

These are deliberate trade-offs for a free-tier, invite-only app; each one names what would change it.

- **Spotify playlists for 5 users.** Spotify apps in development mode only serve a hand-maintained allowlist (5 people), so playlists start with an access request an admin approves. Everyone else still gets the email. Lifting this needs Spotify's extended quota review.
- **Small, shared Spotify quota.** Development-mode apps get undocumented per-endpoint quotas; "Get Artist's Albums" locks out for about 24 hours after roughly 80 calls. So new releases are checked on Friday morning, and again only for artists a playlist build has not checked since the previous Friday. Never on page loads or when someone follows an artist. Every call is counted, a lockout pauses that endpoint app-wide, and the admin is emailed on every failure.
- **Short database retention.** Production Postgres is on Neon's free plan. Point-in-time restore only goes back a few days; there is no separate backup job. A paid Neon plan or an occasional manual export would be the fix if that mattered.
- **Cold starts.** The API runs on Render's free tier, which sleeps after 15 idle minutes and takes up to a minute to wake. The web app says so and retries; the scheduler waits for it. A paid instance, or an uptime ping, removes it.
- **Ticketmaster's catalog is thin.** Many artists, especially hip-hop and R&B, have few or no listed US shows, so an empty "Shows Near You" card is common and says so.
- **US Eastern time.** The Friday run, concert dates and email times assume Eastern. Fine for the current users; per-user time zones would come from settings.
- **Gmail SMTP.** Email goes out through one Gmail account, which suits a few dozen weekly emails. More users would move to a transactional email service.

## More users

The app is sized for a few dozen people on free tiers. Album lookups scale with distinct artists, not followers. Emails and playlist writes scale with users. Past a few dozen, in the order it starts to break:

- **Spotify extended quota.** Development mode caps playlists at 5 users and the artist-albums endpoint at about 80 calls a day (about one call per followed artist on a typical Friday). Spotify's extended quota review removes the allowlist and raises those daily limits. Past roughly 80 distinct artists, the Friday run can still fail until quota rises or discovery moves off Spotify.
- **Transactional email.** One Gmail account will throttle or refuse hundreds of messages in a morning. Move sending to a transactional provider. The Friday job already records each send, so a retry still will not email anyone twice.
- **An always-on API.** Render's free instance sleeps, includes 750 hours a month, and runs the Friday job inside the web process with a pool of 5 database connections. A paid instance that stays awake is the first step. If one Friday run (every artist, then every playlist, then every email) outgrows that process, move the job to its own worker. It is already safe to run again.
- **A paid database.** Neon free suspends compute, caps storage, and keeps a short restore window; there is no off-site backup beyond that. A paid Postgres plan lengthens retention. More than one API instance should use Neon's pooled connection host.
- **Auth0's paid plan.** The free plan caps monthly active users. Public sign-up also needs our own Google OAuth client on a real domain; `workers.dev` cannot be the verified domain Google requires. Matching one person who uses both Google and email (roadmap) matters before the user list grows.
- **Retune the per-user limits.** Search, follow, playlist update, and show checks are capped so one person cannot spend the shared Spotify quota. Those defaults were chosen for the small development-mode quota and should be raised once Spotify allows more.
- **Ticketmaster only if the artist list grows.** Shows are fetched once per artist per week, not once per user. The Discovery API allows 5,000 calls a day, so users are not the limit.
- **Paginate the admin lists.** The users table and the audit log each load in one query. Split them into pages once there are thousands of rows.

## Roadmap

Not done yet, roughly in priority order:

- **One account per person.** Signing in with email/password and with Google using the same address creates two accounts. Plan: match users by verified email instead of Auth0's per-provider id.

## Local setup

Requirements: JDK 25, Docker, Node 24 (`nvm use`).

### Auth0

1. **API** (Applications > APIs): any identifier, e.g. `https://api.newmusicfriday.app`. This is the audience. Enable "Allow Offline Access".
2. **Single Page Application**: Allowed Callback URLs, Logout URLs and Web Origins include `http://localhost:5173` and the deployed Worker URL. Enable **Refresh Token Rotation**. Set a refresh-token lifetime that matches how long you want returning users to stay signed in without clicking again (e.g. 30–90 days under Application > Refresh Token Expiration). The web app uses rotating refresh tokens and falls back to silent re-auth when possible; when the session is fully gone it clears stale cache and sends the user through sign-in again.
3. **Role** `admin` (User Management > Roles), assigned to yourself.
4. **Action**: create a Post Login action from [`auth0/post-login-action.js`](auth0/post-login-action.js), deploy it, and add it to the Login flow.

### Run

```sh
cp api/.env.example api/.env          # fill in AUTH0_DOMAIN, AUTH0_AUDIENCE
cp web/.env.example web/.env.local    # fill in domain, SPA client id, audience

cd api && ./mvnw spring-boot:run      # starts Postgres via compose.yaml, runs Flyway
cd web && npm install && npm run dev  # http://localhost:5173
```

Swagger UI: http://localhost:8080/swagger-ui.html (disabled in production)

## Deploy

API on Render (free, Docker), database on Neon (free), web on a Cloudflare Worker that serves the static build and triggers the weekly run on a Friday schedule (`web/cloudflare.config.ts`, `web/worker/index.ts`). The `prod` profile (`application-prod.yaml`) is on in the Docker image: JSON logs, `$PORT`, forwarded headers, graceful shutdown, a 5-connection pool, no Swagger, only `health` and `info` exposed.

Check the image locally against the compose database:

```sh
cd api && docker build -t nmf-api .
docker run --rm --env-file .env -p 8081:8080 \
  -e SPRING_DATASOURCE_URL=jdbc:postgresql://host.docker.internal:5432/nmf \
  -e SPRING_DATASOURCE_USERNAME=nmf -e SPRING_DATASOURCE_PASSWORD=nmf nmf-api
```

1. **Neon**: create a project (Postgres 18, region AWS us-east-2 to sit next to Render's Ohio region). From Connect, take the direct (not pooled) host; a single app instance with its own small pool gains nothing from PgBouncer. Flyway creates the schema on first start.
2. **Render**: New > Blueprint, pick this repo; it reads [`render.yaml`](render.yaml) and asks for each secret. Use fresh values for production, not the local ones:
   - `SPRING_DATASOURCE_URL` = `jdbc:postgresql://<neon-host>/<db>?sslmode=require`, plus `_USERNAME` / `_PASSWORD`
   - `API_URL` = the Render URL; `WEB_URL` and `CORS_ALLOWED_ORIGINS` = the Worker URL (`https://new-music-friday.tmartin024.workers.dev`)
   - `SPOTIFY_REDIRECT_URI` = `<API_URL>/spotify/callback`
   - `SPOTIFY_TOKEN_KEY` and `JOBS_SECRET` are generated by Render
3. **Cloudflare** (web + schedule), from `web/` with `cf auth login` done once:
   - Create `web/.env.production` with the four `VITE_*` values from `.env.example` (all public; they ship in the JS bundle), `VITE_API_URL` = the Render URL.
   - `npm run deploy` builds and deploys the Worker. `public/_headers` sets security and cache headers; pages (`/settings`, `/admin`) are client-side routes, so any unknown path serves `index.html`.
   - `npx wrangler secret put JOBS_SECRET --name new-music-friday`, pasting `JOBS_SECRET` from Render's Environment tab (the first deploy used a random placeholder, since a Worker can't be created without its declared secrets).
   - After that, CI deploys the Worker on every push to `main` once the API and web jobs pass. It needs repository secrets `CLOUDFLARE_API_TOKEN` (Edit Cloudflare Workers template) and `CLOUDFLARE_ACCOUNT_ID`, and the four `VITE_*` values as repository variables (`gh variable set -f web/.env.production`).
   - The schedule runs Fridays at 11:00 and 15:00 UTC (6 and 10 AM EST, 7 and 11 AM EDT). Each call waits for the sleeping API to wake, then `POST /internal/jobs/weekly`; the run happens once per Friday, so the second call only resumes a failed run. Logs are in the Worker's Observability tab.
4. **Auth0**: add the Worker URL to the SPA's Allowed Callback URLs, Logout URLs and Web Origins.
5. **Spotify dashboard**: add `<API_URL>/spotify/callback` as a redirect URI.

Test the schedule locally: `npm run dev` in `web/`, then `curl -X POST "localhost:5173/cdn-cgi/local/explorer/api/local/scheduled?worker=new-music-friday" -H "Content-Type: application/json" -d '{"cron":"0 11 * * FRI"}'`. This starts a real weekly run against whatever `VITE_API_URL` points at, so point it at a fake server unless you mean it.
