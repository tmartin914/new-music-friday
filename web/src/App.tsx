import { useEffect, useState } from 'react'
import { useAuth0 } from '@auth0/auth0-react'
import { useApi, type Me } from './api'
import Artists from './Artists'
import ProfileMenu from './ProfileMenu'

const TAGLINE = 'New releases from your favorite artists, in your inbox every Friday'

function App() {
  const { isLoading, isAuthenticated, error, loginWithRedirect } = useAuth0()
  const api = useApi()
  const [me, setMe] = useState<Me | null>(null)
  const [apiError, setApiError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)

  useEffect(() => {
    if (!isAuthenticated) return
    api<Me>('/me')
      .then(setMe)
      .catch((e: Error) => setApiError(e.message))
  }, [isAuthenticated, api])

  if (isLoading) return <div className="centered muted">Loading…</div>

  if (!isAuthenticated) {
    return (
      <div className="centered">
        <h1>New Music Friday</h1>
        <p className="tagline">{TAGLINE}</p>
        {error && <p className="error">Sign-in failed: {error.message}</p>}
        <button className="primary" onClick={() => loginWithRedirect()}>
          Sign in
        </button>
      </div>
    )
  }

  return (
    <>
      <nav className="topbar">
        <ProfileMenu me={me} onNotice={setNotice} />
      </nav>
      {notice && (
        <div className="toast" role="status">
          {notice}
          <button onClick={() => setNotice(null)}>Dismiss</button>
        </div>
      )}
      <main>
        <h1>New Music Friday</h1>
        <div className="intro">
          <p className="tagline">{TAGLINE}</p>
          <p className="tagline">Only music released since last Friday</p>
        </div>
        {apiError && <p className="error">{apiError}</p>}
        {me && <Artists />}
      </main>
    </>
  )
}

export default App
