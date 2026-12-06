import { useCallback, useEffect, useState } from 'react'
import { useAuth0 } from '@auth0/auth0-react'
import { ApiError, EMAIL_NOT_VERIFIED, useApi, type Flags, type Me } from './api'
import AdminPage from './AdminPage'
import Artists from './Artists'
import ConcertsCard from './ConcertsCard'
import ProfileMenu from './ProfileMenu'
import SettingsCard from './SettingsCard'
import SpotifyCard from './SpotifyCard'
import VerifyEmail from './VerifyEmail'
import { zipPromptSkipped } from './settings'
import ZipPrompt from './ZipPrompt'

const TAGLINE = 'New releases from your favorite artists, in your inbox every Friday'

const SPOTIFY_OUTCOMES: Record<string, string> = {
  connected: 'Spotify connected. Building your playlist now.',
  cancelled: 'Spotify connection cancelled',
  expired: 'That Spotify sign-in link expired. Try connecting again.',
  'not-approved': "Your Spotify access isn't approved",
  error: "Couldn't connect Spotify. Try again.",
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

export type View = 'home' | 'settings' | 'admin'

function viewFromHash(): View {
  if (window.location.hash === '#admin') return 'admin'
  if (window.location.hash === '#settings') return 'settings'
  return 'home'
}

const TITLES: Record<View, string> = { home: 'New Music Friday', settings: 'Settings', admin: 'Admin' }

function App() {
  const { isLoading, isAuthenticated, error, loginWithRedirect } = useAuth0()
  const api = useApi()
  const [me, setMe] = useState<Me | null>(null)
  const [flags, setFlags] = useState<Flags>({})
  const [apiError, setApiError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(initialNotice)
  const [view, setView] = useState<View>(viewFromHash)
  const [zipSkipped, setZipSkipped] = useState(false)
  const [unverified, setUnverified] = useState(false)

  useEffect(() => {
    const onHashChange = () => setView(viewFromHash())
    window.addEventListener('hashchange', onHashChange)
    return () => window.removeEventListener('hashchange', onHashChange)
  }, [])

  const loadUser = useCallback(
    () =>
      Promise.all([api<Me>('/me'), api<Flags>('/me/flags')])
        .then(([me, flags]) => {
          setMe(me)
          setFlags(flags)
        })
        .catch((e: Error) => {
          if (e instanceof ApiError && e.type === EMAIL_NOT_VERIFIED) setUnverified(true)
          else setApiError(e.message)
        }),
    [api],
  )

  useEffect(() => {
    if (isAuthenticated) loadUser()
  }, [isAuthenticated, loadUser])

  const page: View = view === 'admin' && !me?.roles.includes('ADMIN') ? 'home' : view
  const askForZip = !!me && !!flags.concerts && !me.zip && !zipSkipped && !zipPromptSkipped(me)

  if (isLoading) return <div className="centered muted">Loading…</div>

  if (!isAuthenticated) {
    return (
      <div className="centered">
        <h1>New Music Friday</h1>
        <p className="tagline">{TAGLINE}</p>
        {error && <p className="error">Sign-in failed: {error.message}</p>}
        <button className="primary" onClick={() => loginWithRedirect()}>
          Sign In
        </button>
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
        <div className="toast" role="status">
          {notice}
          <button onClick={() => setNotice(null)}>Dismiss</button>
        </div>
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
            <a className="back-link" href="#">
              Back to my artists
            </a>
          )}
        </div>
        {apiError && <p className="error">{apiError}</p>}
        {me && page === 'admin' && <AdminPage onNotice={setNotice} />}
        {me && page === 'settings' && (
          <SettingsCard me={me} showConcertSettings={!!flags.concerts} onSaved={setMe} onNotice={setNotice} />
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
    </>
  )
}

export default App
