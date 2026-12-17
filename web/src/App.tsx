import { lazy, Suspense, useEffect, useState } from 'react'
import { useAuth0 } from '@auth0/auth0-react'
import { ApiError, EMAIL_NOT_VERIFIED, useApi, type Flags, type Me } from './api'
import Artists from './Artists'
import ConcertsCard from './ConcertsCard'
import DeleteAccountCard from './DeleteAccountCard'
import PrivacyPage from './PrivacyPage'
import ProfileMenu from './ProfileMenu'
import SettingsCard from './SettingsCard'
import SpotifyCard from './SpotifyCard'
import VerifyEmail from './VerifyEmail'
import Link from './Link'
import { currentView, onNavigate, PATHS, type View } from './router'
import { zipPromptSkipped } from './settings'
import Toast from './Toast'
import ZipPrompt from './ZipPrompt'

/** Only admins open it, so everyone else skips downloading it. */
const AdminPage = lazy(() => import('./admin/AdminPage'))

const TAGLINE = 'New releases from your favorite artists, in your inbox every Friday'

const SPOTIFY_OUTCOMES: Record<string, string> = {
  connected: 'Spotify connected. Building your playlist now.',
  cancelled: 'Spotify connection cancelled',
  expired: 'That Spotify sign-in link expired. Try connecting again.',
  'not-approved': "Your Spotify access isn't approved",
  reauthorize:
    'Spotify already approved this app earlier but did not give us a new key. Remove New Music Friday at open.spotify.com/account/apps, then connect again here.',
  'not-allowlisted':
    "Spotify signed you in, but that Spotify account isn't on the app's developer allowlist. Sign in with the exact account your admin added in the Spotify Developer Dashboard (User Management), or ask them to add you.",
  error: "Couldn't connect Spotify. Try connecting again in a minute.",
}

/** Reads and clears the result the API appends when Spotify sign-in redirects back here. */
function takeSpotifyOutcome(): string | null {
  const params = new URLSearchParams(window.location.search)
  const outcome = params.get('spotify')
  if (!outcome) return null
  params.delete('spotify')
  const query = params.toString()
  window.history.replaceState(null, '', window.location.pathname + (query ? `?${query}` : ''))
  return SPOTIFY_OUTCOMES[outcome] ?? SPOTIFY_OUTCOMES.error
}

const initialNotice = takeSpotifyOutcome()

/** The API runs on Render's free tier, which sleeps when idle and takes up to about a minute to wake. */
const SLOW_LOAD_MS = 3_000
const WAKE_RETRY_MS = 5_000
const WAKE_DEADLINE_MS = 90_000

/** No response at all (the sleeping server's proxy doesn't send CORS headers) or the proxy's own gateway errors. */
function stillWaking(e: unknown): boolean {
  return e instanceof TypeError || (e instanceof ApiError && [502, 503, 504].includes(e.status))
}

const TITLES: Record<View, string> = {
  home: 'New Music Friday',
  settings: 'Settings',
  admin: 'Admin',
  privacy: 'Privacy Policy',
}

function Footer() {
  return (
    <footer className="footer">
      <Link href={PATHS.privacy}>Privacy</Link>
    </footer>
  )
}

function App() {
  const { isLoading, isAuthenticated, error, loginWithRedirect } = useAuth0()
  const api = useApi()
  const [me, setMe] = useState<Me | null>(null)
  const [flags, setFlags] = useState<Flags>({})
  const [apiError, setApiError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(initialNotice)
  const [view, setView] = useState<View>(currentView)
  const [zipSkipped, setZipSkipped] = useState(false)
  const [unverified, setUnverified] = useState(false)

  useEffect(() => onNavigate(() => setView(currentView())), [])

  const [slowLoad, setSlowLoad] = useState(false)

  useEffect(() => {
    if (!isAuthenticated) return
    let cancelled = false
    let retry: ReturnType<typeof setTimeout> | undefined
    const deadline = Date.now() + WAKE_DEADLINE_MS
    const attempt = () =>
      Promise.all([api<Me>('/me'), api<Flags>('/me/flags')])
        .then(([me, flags]) => {
          if (cancelled) return
          setMe(me)
          setFlags(flags)
        })
        .catch((e: Error) => {
          if (cancelled) return
          if (stillWaking(e) && Date.now() < deadline) retry = setTimeout(attempt, WAKE_RETRY_MS)
          else if (e instanceof ApiError && e.type === EMAIL_NOT_VERIFIED) setUnverified(true)
          else if (stillWaking(e)) setApiError("The server didn't wake up. Try again in a minute.")
          else setApiError(e.message)
        })
    attempt()
    return () => {
      cancelled = true
      clearTimeout(retry)
    }
  }, [isAuthenticated, api])

  useEffect(() => {
    if (!isAuthenticated) return
    const timer = setTimeout(() => setSlowLoad(true), SLOW_LOAD_MS)
    return () => clearTimeout(timer)
  }, [isAuthenticated])

  const page: View = view === 'admin' && me && !me.roles.includes('ADMIN') ? 'home' : view
  const askForZip = !!me && !!flags.concerts && !me.zip && !zipSkipped && !zipPromptSkipped(me)

  useEffect(() => {
    document.title = page === 'home' ? TITLES.home : `${TITLES[page]} · ${TITLES.home}`
  }, [page])

  if (view === 'privacy') return <PrivacyPage />

  if (isLoading) return <div className="centered muted">Loading…</div>

  if (!isAuthenticated) {
    return (
      <div className="centered">
        <h1>New Music Friday</h1>
        <p className="tagline">{TAGLINE}</p>
        {error && <p className="error">Sign-in failed: {error.message}</p>}
        <button
          className="primary"
          onClick={() => loginWithRedirect({ appState: { returnTo: window.location.pathname } })}
        >
          Sign In
        </button>
        <Footer />
      </div>
    )
  }

  if (unverified) return <VerifyEmail />

  return (
    <>
      <nav className="topbar">
        <ProfileMenu me={me} view={view} onNotice={setNotice} />
      </nav>
      {notice && (
        <Toast>
          {notice}
          <button onClick={() => setNotice(null)}>Dismiss</button>
        </Toast>
      )}
      <main>
        <h1>{TITLES[page]}</h1>
        <div className="intro">
          {page === 'home' ? (
            <>
              <p className="tagline">{TAGLINE}</p>
              <p className="tagline">Only music released since last Friday</p>
            </>
          ) : (
            <Link className="back-link" href={PATHS.home}>
              Back to My Artists
            </Link>
          )}
        </div>
        {apiError && <p className="error">{apiError}</p>}
        {!me && !apiError && slowLoad && (
          <p className="muted" role="status">
            Waking up the server. It sleeps when nobody's using it, so this can take up to a minute.
          </p>
        )}
        {me && page === 'admin' && (
          <Suspense fallback={<p className="muted">Loading…</p>}>
            <AdminPage onNotice={setNotice} />
          </Suspense>
        )}
        {me && page === 'settings' && (
          <div className="stack">
            <SettingsCard me={me} showConcertSettings={!!flags.concerts} onSaved={setMe} onNotice={setNotice} />
            <DeleteAccountCard />
          </div>
        )}
        {me && page === 'home' && askForZip && (
          <ZipPrompt me={me} onSaved={setMe} onSkip={() => setZipSkipped(true)} />
        )}
        {me && page === 'home' && !askForZip && (
          <div className="stack">
            <Artists />
            {flags.concerts && <ConcertsCard me={me} onNotice={setNotice} />}
            <SpotifyCard playlistsPaused={flags['playlist-build'] === false} onNotice={setNotice} />
          </div>
        )}
      </main>
      <Footer />
    </>
  )
}

export default App
