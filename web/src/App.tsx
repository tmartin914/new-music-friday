import { useEffect, useState } from 'react'
import { useAuth0 } from '@auth0/auth0-react'
import { apiGet, type Me } from './api'

function App() {
  const { isLoading, isAuthenticated, error, loginWithRedirect, logout, getAccessTokenSilently } = useAuth0()
  const [me, setMe] = useState<Me | null>(null)
  const [apiError, setApiError] = useState<string | null>(null)

  useEffect(() => {
    if (!isAuthenticated) return
    const loadMe = async () => {
      const token = await getAccessTokenSilently()
      if (!token) throw new Error('No access token')
      setMe(await apiGet<Me>('/me', token))
    }
    loadMe().catch((e: Error) => setApiError(e.message))
  }, [isAuthenticated, getAccessTokenSilently])

  if (isLoading) return <main>Loading…</main>
  if (error) return <main>Sign-in failed: {error.message}</main>

  if (!isAuthenticated) {
    return (
      <main>
        <h1>New Music Friday</h1>
        <p>New releases from the artists you follow, every Friday morning.</p>
        <button onClick={() => loginWithRedirect()}>Sign in</button>
      </main>
    )
  }

  return (
    <main>
      <h1>New Music Friday</h1>
      {apiError && <p role="alert">API error: {apiError}</p>}
      {me && (
        <>
          <p>
            Signed in as {me.name ?? me.email} ({me.roles.join(', ')})
          </p>
          <pre>{JSON.stringify(me, null, 2)}</pre>
        </>
      )}
      <button onClick={() => logout({ logoutParams: { returnTo: window.location.origin } })}>Sign out</button>
    </main>
  )
}

export default App
