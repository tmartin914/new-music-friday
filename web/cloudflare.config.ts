import { bindings, defineConfig, triggers } from 'cf/config'
import { loadEnv } from 'vite'

import * as entrypoint from './worker/index.ts' with { type: 'cf-worker' }
import { CATCH_UP_SCHEDULE } from './worker/schedules.ts'

export default defineConfig(({ mode }) => {
  // Same VITE_API_URL the client build uses (.env.production for deploys, .env.local for dev).
  const { VITE_API_URL } = loadEnv(mode ?? 'production', import.meta.dirname, 'VITE_')
  return {
    worker: {
      name: 'new-music-friday',
      compatibilityDate: '2026-12-05',
      entrypoint,
      workersDev: true,
      // Per-version URLs would be public copies of the site that Auth0 and CORS don't allow anyway.
      previewUrls: false,
      assets: {
        // Page paths (/settings, /admin) are client-side routes, so any unknown path serves index.html.
        notFoundHandling: 'single-page-application',
      },
      env: {
        API_URL: bindings.text(VITE_API_URL ?? 'http://localhost:8080'),
        // npx wrangler secret put JOBS_SECRET --name new-music-friday (same value as the API's JOBS_SECRET)
        JOBS_SECRET: bindings.secret(),
      },
      triggers: [
        // Fridays in UTC: 11:00 is 6 AM EST / 7 AM EDT; 15:00 is the backup run.
        triggers.scheduled({ schedule: '0 11 * * FRI' }),
        triggers.scheduled({ schedule: '0 15 * * FRI' }),
        // Checks releases for follows made while Spotify had paused album lookups (see worker/index.ts).
        triggers.scheduled({ schedule: CATCH_UP_SCHEDULE }),
      ],
      observability: { enabled: true },
    },
  }
})
