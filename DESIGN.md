# New Music Friday (Java rebuild) — design

Multi-user rebuild of `~/Documents/projects/spotify/NewMusicFriday` (Node, single user, GitHub Action + cron-job.org) in Java / Spring Boot / Postgres / React. Also a portfolio piece for Java/Spring Boot roles (e.g. Envestnet Senior SDE: OAuth/OIDC, RBAC, feature flags, REST on AWS, relational DB, observability). Every decision should follow current best practice and be defensible in an interview.

## What it does

- Anyone can sign up (Auth0). Users search Spotify artists and subscribe.
- Every Friday 8:00am New York time, each user gets an email: one card per artist with new albums/EPs/singles (links to Spotify), plus newly announced Ticketmaster shows near their location.
- Release rules same as today: email lists what's new since last Friday; playlist covers the last 30 days.
- Users set a zip code + radius at signup and can change it in Settings.
- Optional: request Spotify access. Connecting Spotify only adds one thing: a playlist rebuilt in their own Spotify account each Friday. Without it there's no playlist, just links.
- Every email has a one-click unsubscribe link.

## Spotify access approval

Spotify development mode allows only a small allowlist of connected users (~25), and there's no API to manage that list; it's edited by hand in the Spotify developer dashboard.

1. User clicks "Request Spotify playlist" → `access_requests` row (pending).
2. Admin (Tyler) gets an email: "X requested Spotify access (18/25 slots used)".
3. Tyler adds their email in the Spotify dashboard, then clicks Approve in the admin page → user gets an email → clicks Connect Spotify.
4. Remove: app deletes their tokens, stops their playlist, frees the slot, reminds Tyler to remove them in the dashboard. User drops back to email-only.
5. All of it goes to the audit log.

Reuse the existing Spotify developer app from NewMusicFriday; add the live HTTPS redirect URI when deployed.

## Architecture

- **Frontend:** React (Vite) on Cloudflare Pages. Auth0 React SDK; sends the Auth0 access token to the API. Pages: My artists, Spotify (request/connect), Settings (zip, radius, unsubscribe), Admin (access requests, users, job runs, feature flags, audit log).
- **API:** Spring Boot (latest LTS Java + latest Spring Boot from start.spring.io), Maven, Docker, hosted on Render free tier (sleeps when idle; cron call wakes it).
- **Auth:** Auth0 (free tier; users can sign in with Google through it). API is an OAuth2 resource server validating Auth0 JWTs, including audience. Roles `USER` / `ADMIN` from a token claim (Auth0 role + Action). `@PreAuthorize` on admin endpoints. Spotify approval is data in Postgres, not a role.
- **DB:** Postgres (Docker locally, Neon free tier live). Flyway owns the schema; Hibernate `ddl-auto=validate`. Spring Data JPA.
- **Spotify:** client-credentials token for artist search and release lookups; authorization-code flow for users who connect, callback handled by the backend, refresh tokens encrypted at rest (key from env var).
- **Weekly job:** cron-job.org → `POST /internal/jobs/weekly` with a secret header. Collect distinct artists across all subscriptions and fetch each once; store new releases; per user build the email and rebuild the playlist if connected. Idempotent: one run per Friday date, so retries never double-send. Record a `job_runs` row; email admin on failure.
- **Email:** Gmail SMTP (existing app password) via Spring Mail.
- **Concerts:** Ticketmaster Discovery API by postal code + radius, behind the `concerts` flag.
- **Feature flags:** small homegrown service: global on/off + per-user overrides. First flags: `concerts`, `playlist-build`.
- **Observability:** Actuator health + Micrometer metrics, JSON logs, job-run history in admin UI.

## Tables

`users` (auth0 sub, email, name, zip, radius_miles, unsubscribed) · `artists` · `subscriptions` · `releases` (spotify album id, artist, type, release date, first_seen_at) · `spotify_connections` (user, encrypted refresh token, playlist id, connected_at) · `access_requests` (user, status pending/approved/denied/revoked, decided_by, decided_at) · `job_runs` · `email_deliveries` · `feature_flags` · `flag_overrides` · `audit_log` (actor, action, target, before, after, at) · concert tracking (artist's Ticketmaster match + shows already emailed per user).

## Auth0 config (created Dec 5)

None of these are secrets; the SPA is a public client with no secret.

- Tenant / domain: `dev-cwcci2cjvb1wtc8w.us.auth0.com`
- Tenant friendly name "New Music Friday" (shown on the login/consent screens instead of the tenant ID)
- API "New Music Friday API": audience `https://api.new-music-friday`, RS256, 24h token lifetime, "allow skipping user consent" on (first-party app; Auth0 still shows consent on localhost)
- SPA "New Music Friday Web": client ID `8Dt8GbZRbxIjreFATTo6INAe9AURYWww`; grants authorization code (PKCE) + refresh token only, implicit disabled; callback/logout/origins `http://localhost:5173` (add the Cloudflare Pages URL when deployed)
- Role `admin` (`rol_k6XTqEcp9Avepar7`), assigned to Tyler (`google-oauth2|112625770087667836345`) on Dec 5. To grant it to someone else: `auth0 users search --query "email:\"<email>\""` then `auth0 users roles assign <user_id> --roles rol_k6XTqEcp9Avepar7`.
- Action `add-roles-to-tokens` (post-login, deployed and bound): adds claim `https://new-music-friday/roles` (array of role names) to access and ID tokens, plus `https://new-music-friday/email` (only if verified) and `https://new-music-friday/name` to access tokens. Spring maps roles to `ROLE_ADMIN` etc.; `GET /me` uses email/name to create the user. Source: `auth0/post-login-action.js`.
- Connections: Google + email/password both enabled for the SPA. Google currently uses Auth0's dev keys, which is fine locally; before going live, create a Google OAuth client and plug it in.

## Code conventions

- Package by feature (`artists/`, `subscriptions/`, `access/`, `jobs/`, `flags/`, `audit/`), not by layer.
- Request/response DTOs as records; never expose entities.
- Bean Validation on input; errors as `ProblemDetail` (RFC 9457).
- Constructor injection; typed `@ConfigurationProperties`; secrets only from env vars.
- springdoc OpenAPI / Swagger UI.
- Tests later (JUnit, MockMvc security tests per role, Testcontainers Postgres, WireMock for Spotify), then GitHub Actions CI.

## Build order

1. Install JDK (`brew install --cask temurin`; Maven and Docker already installed). Tyler creates Auth0 tenant, API (audience), SPA app, `admin` role assigned to himself.
2. Skeleton: Spring Boot + Docker Compose Postgres + Flyway + Auth0 login end to end + `GET /me`.
3. Artist search/subscribe; import Tyler's `artists.json` from the old repo.
4. Weekly job + email.
5. Access requests + Spotify connect + playlists.
6. Feature flags, concerts, zip settings.
7. Admin pages + audit log.
8. Deploy: Render + Neon + Cloudflare Pages; point cron-job.org at it; retire the old GitHub Action whenever.
9. Tests + CI.

Public GitHub repo (link from resume). Secrets live in Render/GitHub settings only.
