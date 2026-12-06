/**
 * Serves the built web app (static assets, configured in cloudflare.config.ts) and triggers the API's jobs on a
 * schedule. The weekly run is idempotent per Friday, so the backup schedule is a no-op when the first one succeeded and
 * resumes it when it failed. The catch-up checks follows Spotify's rate limit kept from being checked.
 */
import { CATCH_UP_SCHEDULE } from './schedules.ts'

/** Render's free tier sleeps when idle and takes up to about a minute to wake. */
const WAKE_ATTEMPTS = 12
const WAKE_INTERVAL_MS = 10_000

export default {
  // Only requests that match no asset and aren't page navigations reach here.
  fetch() {
    return new Response('Not found', { status: 404 })
  },

  async scheduled(controller, env) {
    const job = controller.cron === CATCH_UP_SCHEDULE ? 'catch-up' : 'weekly'
    await wake(env.API_URL)
    const response = await fetch(`${env.API_URL}/internal/jobs/${job}`, {
      method: 'POST',
      headers: { 'X-Job-Secret': env.JOBS_SECRET },
    })
    const body = await response.text()
    console.log(`${job} trigger (${controller.cron}): ${response.status} ${body.slice(0, 200)}`)
    if (!response.ok) {
      throw new Error(`${job} trigger failed with ${response.status}`)
    }
  },
} satisfies ExportedHandler<Env>

async function wake(apiUrl: string): Promise<void> {
  for (let attempt = 1; attempt <= WAKE_ATTEMPTS; attempt++) {
    try {
      const response = await fetch(`${apiUrl}/actuator/health`)
      if (response.ok) return
    } catch {
      // Still starting.
    }
    await new Promise((resolve) => setTimeout(resolve, WAKE_INTERVAL_MS))
  }
  throw new Error(`API at ${apiUrl} did not become healthy`)
}
