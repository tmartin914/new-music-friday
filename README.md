# New Music Friday

Weekly email of new releases (and nearby shows) from the Spotify artists you follow. See [DESIGN.md](DESIGN.md).

- `api/`: Spring Boot 4 / Java 25, Postgres, Flyway, Auth0 JWT resource server
- `web/`: React + Vite, Auth0 React SDK
- `auth0/`: Auth0 Action source

## Local setup

Requirements: JDK 25, Docker, Node 24 (`nvm use`).

### Auth0

1. **API** (Applications > APIs): any identifier, e.g. `https://api.newmusicfriday.app`. This is the audience. Enable "Allow Offline Access".
2. **Single Page Application**: Allowed Callback URLs, Logout URLs and Web Origins = `http://localhost:5173`. Under Refresh Token Rotation, enable rotation.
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

API on Render (free, Docker), database on Neon (free), web on Cloudflare Pages, weekly job triggered by cron-job.org. The `prod` profile (`application-prod.yaml`) is on in the Docker image: JSON logs, `$PORT`, forwarded headers, graceful shutdown, a 5-connection pool, no Swagger, only `health` and `info` exposed.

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
   - `API_URL` = the Render URL; `WEB_URL` and `CORS_ALLOWED_ORIGINS` = the Pages URL
   - `SPOTIFY_REDIRECT_URI` = `<API_URL>/spotify/callback`
   - `SPOTIFY_TOKEN_KEY` = `openssl rand -base64 32`; `JOBS_SECRET` = `openssl rand -hex 32`
3. **Cloudflare Pages**: connect the repo with root directory `web`, build command `npm run build`, output `dist`, and env vars `NODE_VERSION=24`, `VITE_AUTH0_DOMAIN`, `VITE_AUTH0_CLIENT_ID`, `VITE_AUTH0_AUDIENCE`, `VITE_API_URL` (the Render URL). Routing is hash-based, so no SPA fallback is needed; `public/_headers` sets security and cache headers.
4. **Auth0**: add the Pages URL to the SPA's Allowed Callback URLs, Logout URLs and Web Origins.
5. **Spotify dashboard**: add `<API_URL>/spotify/callback` as a redirect URI.
6. **cron-job.org** (America/New_York, Fridays): `GET <API_URL>/actuator/health` at 5:55 to wake the sleeping instance, then `POST <API_URL>/internal/jobs/weekly` with header `X-Job-Secret` at 6:00, and again at 10:00 (a no-op if the first run succeeded; resumes it if it failed).
