import { useEffect, useState } from 'react'
import { useAuth0 } from '@auth0/auth0-react'
import { useApi, type Flags, type Me } from './api'
import AdminPage from './AdminPage'
import Artists from './Artists'
import ConcertsCard from './ConcertsCard'
import ProfileMenu from './ProfileMenu'
import SettingsCard from './SettingsCard'
import SpotifyCard from './SpotifyCard'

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

export type View = 'home' | 'admin'

function viewFromHash(): View {
  return window.location.hash === '#admin' ? 'admin' : 'home'
}

function App() {
  const { isLoading, isAuthenticated, error, loginWithRedirect } = useAuth0()
  const api = useApi()
  const [me, setMe] = useState<Me | null>(null)
  const [flags, setFlags] = useState<Flags>({})
  const [apiError, setApiError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(initialNotice)
  const [view, setView] = useState<View>(viewFromHash)

  useEffect(() => {
    const onHashChange = () => setView(viewFromHash())
    window.addEventListener('hashchange', onHashChange)
    return () => window.removeEventListener('hashchange', onHashChange)
  }, [])

  useEffect(() => {
    if (!isAuthenticated) return
    Promise.all([api<Me>('/me'), api<Flags>('/me/flags')])
      .then(([me, flags]) => {
        setMe(me)
        setFlags(flags)
      })
      .catch((e: Error) => setApiError(e.message))
  }, [isAuthenticated, api])

  const isAdminView = view === 'admin' && !!me?.roles.includes('ADMIN')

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
        <h1>{isAdminView ? 'Admin' : 'New Music Friday'}</h1>
        <div className="intro">
          {isAdminView ? (
            <a className="back-link" href="#">
              Back to my artists
            </a>
          ) : (
            <>
              <p className="tagline">{TAGLINE}</p>
              <p className="tagline">Only music released since last Friday</p>
            </>
          )}
        </div>
        {apiError && <p className="error">{apiError}</p>}
        {me &&
          (isAdminView ? (
            <AdminPage onNotice={setNotice} />
          ) : (
            <div className="stack">
              <Artists />
              {flags.concerts && <ConcertsCard me={me} onNotice={setNotice} />}
              <SpotifyCard playlistsPaused={flags['playlist-build'] === false} onNotice={setNotice} />
              <SettingsCard me={me} showConcertSettings={!!flags.concerts} onSaved={setMe} onNotice={setNotice} />
            </div>
          ))}
      </main>
    </>
  )
}

export default App
