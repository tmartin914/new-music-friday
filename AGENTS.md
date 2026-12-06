# Agent Guide

Read [DESIGN.md](DESIGN.md) first: it holds the decisions, constraints and build history. This file is how to work in the repo.

## Commands

| Task | Command |
|---|---|
| API tests (needs Docker) | `cd api && ./mvnw test` |
| Run the API (starts Postgres via `compose.yaml`) | `cd api && ./mvnw spring-boot:run` |
| Web dev server (Cloudflare Worker + Vite) | `cd web && npm run dev` (Node 24, `nvm use`) |
| Web lint / build | `cd web && npm run lint && npm run build` |
| Deploy web + weekly schedule | `cd web && npm run deploy` (needs `cf auth login` and `web/.env.production`) |
| Production image | `cd api && docker build -t nmf-api .` |
| Local database | `cd api && docker compose exec -T postgres psql -U nmf -d nmf` |

If `java -version` isn't 25, set `JAVA_HOME` to a JDK 25 (Homebrew: `/opt/homebrew/opt/openjdk/libexec/openjdk.jdk/Contents/Home`).

Done means: `./mvnw test` passes, web lint and build are clean, and `DESIGN.md` is updated if a decision changed. CI runs the same plus a Docker build; Render deploys only after CI passes on `main`. Verify locally (API + `npm run dev`, checked in Cursor's browser, where the owner's Auth0 sign-in persists); don't wait on CI or deploys after pushing.

## Rules

- **Never print secrets.** `api/.env` and `web/.env.local` hold real credentials. To inspect them, mask values: `sed -E 's/=.+/=<set>/' api/.env`. Never commit them; this repo is public.
- **Spotify quota is scarce and shared.** Development-mode Spotify apps have small, undocumented per-endpoint daily quotas; "Get Artist's Albums" locks out for about 24 hours after roughly 80 calls. Don't trigger the weekly run, release refreshes or bulk follows to test something; use the integration tests (Spotify points at an unreachable address there). Check `spotify_rate_limits` before calling Spotify by hand.
- **Ticketmaster puts its API key in the URL.** Never log request URLs or wrap its exceptions with a cause that carries one.
- **Schema changes are new Flyway migrations** (`api/src/main/resources/db/migration/V<n>__name.sql`). Never edit an applied one; Hibernate only validates.
- **Cloudflare uses the `cf` CLI** (`web/cloudflare.config.ts`); don't add a Wrangler config. Wrangler only for what `cf` lacks yet (`npx wrangler secret put`, `npx wrangler tail`).
- **Don't run Python** (owner preference). Use the shell, Java or Node.

## Conventions

- Package by feature (`artists/`, `limits/`, `playlists/` ...). Records for DTOs, `ProblemDetail` errors, constructor injection, typed `@ConfigurationProperties`.
- `JdbcClient` for queries and anything set-based; JPA entities for simple aggregates.
- Keep Spotify and other HTTP calls outside database transactions (`TransactionTemplate` around just the writes).
- Changes made by admins are written with `AuditLog` in the same transaction.
- Per-user limits go through `UsageLimits` (admins are exempt via `Roles.isAdmin`); new limited actions add a `Limit` value.
- New integration tests extend `IntegrationTest` (Testcontainers Postgres, mocked `JwtDecoder` with `admin-token` / `user-token`, mocked `Mailer`).
- Comments only for constraints the code can't show. Match the surrounding style.
- UI copy follows `.cursor/rules/ui-capitalization.mdc`.

## Owner To-Dos

Open questions and tasks for the owner live in `TODO.md` (git-ignored, local only). Add to it when you're blocked on a decision or something only the owner can do (dashboards, logins, accounts), and check items off when done.
