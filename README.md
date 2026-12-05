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

Swagger UI: http://localhost:8080/swagger-ui.html
