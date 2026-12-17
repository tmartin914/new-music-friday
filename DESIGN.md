# New Music Friday (Java rebuild) — design

Multi-user rebuild of `~/Documents/projects/spotify/NewMusicFriday` (Node, single user, GitHub Action + cron-job.org) in Java / Spring Boot / Postgres / React. Also a portfolio piece for Java/Spring Boot roles (e.g. Envestnet Senior SDE: OAuth/OIDC, RBAC, feature flags, REST on AWS, relational DB, observability). Every decision should follow current best practice and be defensible in an interview.

## What it does

- Anyone can sign up (Auth0). Users search Spotify artists and subscribe.
- Every Friday 8:00am New York time, each user gets an email: one card per artist with new albums/EPs/singles (links to Spotify), plus newly announced Ticketmaster shows near their location.
- Release rules same as today: email lists what's new since last Friday; playlist covers the last 30 days.
- Users set a zip code + radius at signup and can change it in Settings. The signup prompt only appears when concerts are on for the user and can be skipped (remembered per device).
- Optional: request Spotify access. Connecting Spotify only adds one thing: a playlist rebuilt in their own Spotify account each Friday. Without it there's no playlist, just links.
- Every email has a one-click unsubscribe link.

## Spotify access approval

Spotify development mode allows only a small allowlist of connected users (5 as of Dec 2026), and there's no API to manage that list; it's edited by hand in the Spotify developer dashboard.

1. User clicks "Request Spotify playlist" → `access_requests` row (pending).
2. Admin (Tyler) gets an email: "X requested Spotify access (3/5 slots used)".
3. Tyler adds their email in the Spotify dashboard, then clicks Approve in the admin page → user gets an email → clicks Connect Spotify.
4. Remove: app deletes their tokens, stops their playlist, frees the slot, reminds Tyler to remove them in the dashboard. User drops back to email-only.
5. All of it goes to the audit log.

### Usage limits

The whole app shares one Spotify quota, so actions that spend it are limited per user, with defaults sized for many users and overrides for individuals. Admins are never limited (checked from the token role), so the owner can use the app freely while it has one real user. Defined in `limits/Limit`:

| Key | Default | Window | Spends |
|---|---|---|---|
| `artist-search` | 30 | 1 minute | 1 search call (only on a cache miss) |
| `artist-follow` | 20 | 24 hours | adds an artist the Friday run and playlist builds will fetch; no album call at follow time |
| `playlist-update` | 3 | 24 hours | an album lookup for each of the user's artists not checked since Friday, then the playlist write |

- Rolling windows: each use is a row in `usage_events`, so a use frees up exactly one window after it happened. `consume` checks and records under a per-user advisory lock so parallel requests can't both take the last one. 429 with "try again in …" when none remain; 403 when an override is 0.
- Overrides in `limit_overrides` (user, limit key, `max_uses`; null = unlimited), set from the admin users table via `PUT/DELETE /admin/users/{id}/limits/{key}`, audited as `LIMIT_OVERRIDE_CHANGED`.
- Artist search results are cached in Postgres for 24 hours by normalized query (`artist_search_cache`); the host sleeps and restarts, so an in-memory cache would rarely be warm. Cached searches are free. Refollowing an artist you already follow is free. A follow checks the limit before calling Spotify, then again under the lock as it's stored (`consumeIf`), so parallel follows can't overshoot. The bulk import (`POST /me/subscriptions/import`) is admin only: it skips the follow limit and looks up every artist on Spotify, and the web app doesn't use it.
- The weekly run deletes usage older than the longest window and expired cache entries.
- The weekly cost scales with distinct followed artists, not users: each artist is checked once per run however many people follow them. The per-endpoint Spotify pause (below) applies to everyone, admins included, because it's Spotify's limit, not ours.
- Album lookups happen in two places. Friday morning, before the email and the playlist update, each followed artist is fetched once (an artist already checked earlier that same morning is skipped, so a retry is cheap). A playlist build (Friday's, "Update Playlist", connecting Spotify, or a test email) fetches only that user's artists who have not been checked since the previous Friday, then builds from what is stored. Following an artist does not call Spotify for albums.

### Spotify quotas (learned Dec 5)

Spotify enforces separate, undocumented daily quotas per endpoint for development-mode apps. The new app hit `QUOTA_EXCEEDED` on "Get Artist's Albums" after roughly 80 calls in a burst, with a ~24h `Retry-After`, while search, artist and album-tracks calls kept working. "Get Several Albums" returns 403 for this app. Search with `tag:new` matches artist names loosely, so it can't replace the albums lookup.

- A long 429 pauses just that endpoint, persisted in `spotify_rate_limits` so restarts don't call it during the penalty.
- `spotify_call_counts` records calls and 429s per endpoint per UTC day, to learn the real quotas.
- The albums lookup was 2 calls per artist (separate album and single pages); it now uses one `include_groups=album,single` request per page, about 1 call per artist when one page is enough. Dev mode still caps the artist-albums endpoint at roughly 80 calls/day (~80 distinct artists per Friday if nothing else spends that quota). If the quota can't cover the artist list, options: move to the older Spotify app (which handled a larger list), extended quota, or a non-Spotify discovery source with Spotify only for resolution.
- One build per user at a time (`spotify_connections.build_started_at` lease, 10 minutes).

The Spotify slot limit (`nmf.spotify.max-users`) stays global since it mirrors Spotify's allowlist; approvals take a transaction-scoped advisory lock so two admins can't both fill the last slot. Spreading release checks across the week doesn't work: releases drop Friday at midnight, so the check has to happen Friday.

Uses its own Spotify developer app "New Music Friday" (created Dec 5; separate from the old NewMusicFriday app, so it has its own user allowlist). Redirect URI `http://127.0.0.1:8080/spotify/callback` (Spotify rejects `localhost`); add the live HTTPS one when deployed. User authorization uses PKCE (required for Spotify apps created after April 2025); the verifier is stored on `spotify_oauth_states` until the callback. Spotify only issues a refresh token the first time a user approves the app — if connect failed after they clicked Agree (e.g. before PKCE shipped), they must remove the app at https://open.spotify.com/account/apps and connect again.

## Architecture

- **Frontend:** React (Vite) served as static assets by a Cloudflare Worker (Cloudflare's current recommendation over Pages; `cf` CLI, `web/cloudflare.config.ts`). The same Worker's cron triggers start the weekly run, replacing cron-job.org: one less account, and the schedule lives in the repo. Auth0 React SDK; sends the Auth0 access token to the API. Pages (path routes via the History API, no router library; reached from the profile menu; old `#settings`/`#admin` links redirect; sign-in returns to the page it started from): My artists with the Spotify and concerts cards, Settings (`/settings`: zip, radius, unsubscribe, delete account), Admin (`/admin`: access requests, users, job runs, feature flags, audit log), and a public Privacy Policy (`/privacy`, no sign-in, linked in the footer; needed for Google's consent screen).
- **Account deletion:** `DELETE /me` deletes the user row and the database cascades to everything else (audit log references are set to null). It doesn't delete the Auth0 login (the API has no Auth0 Management API credentials), so signing in again starts a new, empty account; the policy says to email for full removal. The Spotify playlist is left in the user's account.
- **API:** Spring Boot (latest LTS Java + latest Spring Boot from start.spring.io), Maven, Docker, hosted on Render free tier (sleeps when idle; cron call wakes it).
- **Auth:** Auth0 (free tier; users can sign in with Google through it). API is an OAuth2 resource server validating Auth0 JWTs, including audience. Roles `USER` / `ADMIN` from a token claim (Auth0 role + Action). `@PreAuthorize` on admin endpoints. Spotify approval is data in Postgres, not a role.
- **DB:** Postgres (Docker locally, Neon free tier live). Flyway owns the schema; Hibernate `ddl-auto=validate`. Spring Data JPA.
- **Spotify:** client-credentials token for artist search and release lookups; authorization-code flow for users who connect, callback handled by the backend, refresh tokens encrypted at rest (key from env var).
- **Weekly job:** Cloudflare cron trigger (Fridays 11:00 and 15:00 UTC) → wait for Render to wake → `POST /internal/jobs/weekly` with a secret header. Collect distinct artists across all subscriptions and fetch each once; store new releases; per user build the email and rebuild the playlist if connected. Idempotent: one run per Friday date, so retries never double-send. Record a `job_runs` row; email admin on failure.
- **Cold start:** the web app's first load retries network errors and gateway errors (502/503/504) for up to 90 seconds while Render wakes, and after 3 seconds says the server is waking up rather than showing a blank page.
- **Spotify failures are never silent:** every failed Spotify call (after retries; excluding a 404 the caller expects, like a deleted playlist) emails the admin with the endpoint and Spotify's response, at most once an hour per endpoint and status so an outage sends one email, not one per artist. Users never get failure emails; on the site they see a plain message ("Spotify isn't working right now… We've been notified."), with the technical reason kept for logs. A playlist build fails rather than replacing the playlist with a partial track list.
- **Email:** Gmail SMTP (existing app password) via Spring Mail.
- **Concerts:** behind the `concerts` flag. The weekly run (and following an artist) fetches each followed artist's upcoming US shows from the Ticketmaster Discovery API once and stores them with venue coordinates; each user's shows are a haversine distance query from their zip's centroid (Census 2024 ZCTA file bundled as `geo/zip-codes.csv`, no geocoding API). Artist matching prefers the Ticketmaster attraction whose Spotify link has the artist's id, else an exact normalized name match with the most upcoming events; misses are rechecked after 30 days. Filters: segment "Music", not cancelled, not tribute/themed nights or add-ons (parking, lounges); premium-seat prefixes stripped from names; one show per artist/venue/day. Each show goes in one weekly email per user (`concert_notifications`): the email lists only new nearby shows (or one line saying there are none this week), while the site's card lists every upcoming nearby show with a "New" badge on those not emailed yet. Users can "Check for New Shows" (their own artists only, `concert-check` limit: once per 24 hours; admins unlimited); the card shows when their artists were last checked (`artists.concerts_refreshed_at`). No daily job: the Friday run refreshes right before emailing, and the manual check covers mid-week curiosity. Ticketmaster's catalog is thin for many artists (Dec 2026: 15 US shows across 54 matched hip-hop/R&B artists), so an empty card is common and says so. About 1 call per artist once matched (~15s for 58 artists); quota is 5/sec, 5,000/day. `POST /internal/concerts/refresh` (job secret) or the admin page's Shows card refreshes everyone outside the weekly run.
- **Feature flags:** small homegrown service: global on/off + per-user overrides that win. Flags: `concerts` (off globally) and `playlist-build` (on; turn off to pause all playlist builds, e.g. during a Spotify lockout). `GET /me/flags`; admin `PUT /admin/flags/{key}` and `/admin/flags/{key}/overrides/{userId}`, audited.
- **Observability:** Actuator health + Micrometer metrics, JSON logs, job-run history in admin UI.

## Tables

`users` (auth0 sub, email, name, zip, radius_miles, unsubscribed) · `artists` · `subscriptions` · `releases` (spotify album id, artist, type, release date, first_seen_at) · `spotify_connections` (user, encrypted refresh token, playlist id, connected_at) · `access_requests` (user, status pending/approved/denied/revoked, decided_by, decided_at) · `job_runs` · `email_deliveries` · `feature_flags` · `flag_overrides` · `limit_overrides` · `usage_events` · `artist_search_cache` · `audit_log` (actor, action, target, before, after, at) · concert tracking (artist's Ticketmaster match + shows already emailed per user).

## Auth0 config (created Dec 5)

None of these are secrets; the SPA is a public client with no secret.

- Tenant / domain: `dev-cwcci2cjvb1wtc8w.us.auth0.com`
- Tenant friendly name "New Music Friday" (shown on the login/consent screens instead of the tenant ID)
- API "New Music Friday API": audience `https://api.new-music-friday`, RS256, 24h token lifetime, "allow skipping user consent" on (first-party app; Auth0 still shows consent on localhost)
- SPA "New Music Friday Web": client ID `8Dt8GbZRbxIjreFATTo6INAe9AURYWww`; grants authorization code (PKCE) + refresh token only, implicit disabled; callback/logout/origins include localhost and the Worker URL; rotating refresh tokens with silent iframe fallback when a refresh token is missing; if renewal still fails (`missing_refresh_token`, `invalid_grant`, `login_required`, …) the app clears the stale cache and runs `loginWithRedirect` instead of showing a broken logged-in shell
- Role `admin` (`rol_k6XTqEcp9Avepar7`), assigned to Tyler (`google-oauth2|112625770087667836345`) on Dec 5. To grant it to someone else: `auth0 users search --query "email:\"<email>\""` then `auth0 users roles assign <user_id> --roles rol_k6XTqEcp9Avepar7`.
- Action `add-roles-to-tokens` (post-login, deployed and bound): adds claim `https://new-music-friday/roles` (array of role names) to access and ID tokens, plus `https://new-music-friday/email` (only if verified) and `https://new-music-friday/name` to access tokens. Spring maps roles to `ROLE_ADMIN` etc.; `GET /me` uses email/name to create the user. Source: `auth0/post-login-action.js`. Without a verified email the API answers 403 with problem type `https://new-music-friday/problems/email-not-verified`; the web app shows a "Check Your Email" screen whose button re-runs `loginWithRedirect` (Auth0's session makes it promptless) to get a token carrying the now-verified email.
- Connections: Google + email/password both enabled for the SPA. Google currently uses Auth0's dev keys, which is fine locally; before going live, create a Google OAuth client and plug it in.

## Code conventions

- Package by feature (`artists/`, `subscriptions/`, `access/`, `jobs/`, `flags/`, `audit/`), not by layer.
- Request/response DTOs as records; never expose entities.
- Bean Validation on input; errors as `ProblemDetail` (RFC 9457).
- Constructor injection; typed `@ConfigurationProperties`; secrets only from env vars.
- springdoc OpenAPI / Swagger UI.
- Tests: `./mvnw test` (needs Docker). Integration tests extend `IntegrationTest`: the full app against a Testcontainers Postgres running the real Flyway migrations, tables truncated before each test, tokens decoded by a mocked `JwtDecoder` (so the real filter chain and role mapping run), `Mailer` mocked, Spotify/Ticketmaster pointed at an unreachable address. Ticketmaster JSON parsing is tested against a local JDK `HttpServer`; `SpotifyClientTest` runs the real Spotify client against a fake Spotify (`FakeSpotify`, a JDK `HttpServer` with responses queued per path) the same way (token reuse and refresh, album paging and filtering, short 429 retries, long 429 pauses persisted in Postgres). `WeeklyJobTest` runs the Friday run synchronously against the same fake: each artist fetched once however many followers, playlists rebuilt, one email per user, a finished run never claimed again, a retry after a failed email sending only the missing one, a rate limit failing the run before any email, a failed playlist not stopping emails, a playlist rebuild fetching only artists not checked since Friday. `ConcurrencyTest` races the follow limit and the last Spotify approval slot. The web app's Vitest run covers artist search, the playlist dialog's focus trap, and the cold-start retry.
- CI: `.github/workflows/ci.yml` runs `./mvnw verify` and the web lint, test, and build on pushes to main and PRs.

## Build order

1. Install JDK (`brew install --cask temurin`; Maven and Docker already installed). Tyler creates Auth0 tenant, API (audience), SPA app, `admin` role assigned to himself.
2. Skeleton: Spring Boot + Docker Compose Postgres + Flyway + Auth0 login end to end + `GET /me`.
3. Artist search/subscribe; import Tyler's `artists.json` from the old repo.
4. Weekly job + email.
5. Access requests + Spotify connect + playlists.
6. Feature flags, concerts, zip settings.
7. Admin page (`/admin`, from the profile menu): Spotify access requests, feature flags, users table (per-user flag and usage limit overrides), weekly runs, Spotify quota (paused endpoints + calls per endpoint per day), audit log. Reads come from `admin/AdminQueries`; changes go through each feature's own service so they're validated and audited there.
8. Deploy: Render + Neon + Cloudflare Worker (web + Friday schedule); retire the old GitHub Action whenever. Done in code: `api/Dockerfile` (layered jar on a JRE, non-root, fast-start JIT flags), `application-prod.yaml`, `render.yaml` Blueprint (deploys only after CI passes), `web/cloudflare.config.ts` + `web/worker/index.ts`, `web/public/_headers`; dashboard steps in the README. CI's `deploy-web` job deploys the Worker on pushes to `main` after the API and web jobs pass.
9. Tests + CI.

Public GitHub repo (link from resume). Secrets live in Render/GitHub settings only.
