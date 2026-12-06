import { useState } from 'react'
import { useAuth0 } from '@auth0/auth0-react'
import { useApi } from './api'
import Link from './Link'
import { PATHS } from './router'

export default function DeleteAccountCard() {
  const api = useApi()
  const { logout } = useAuth0()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const deleteAccount = async () => {
    if (!window.confirm("Delete your New Music Friday account and everything in it? This can't be undone.")) return
    setError(null)
    setBusy(true)
    try {
      await api('/me', { method: 'DELETE' })
      await logout({ logoutParams: { returnTo: window.location.origin } })
    } catch (e) {
      setError((e as Error).message)
      setBusy(false)
    }
  }

  return (
    <div className="card delete-account-card">
      <h2>Delete Account</h2>
      <p>
        Deletes your followed artists, settings, Spotify connection and email history right away. Your playlist stays in
        your Spotify. See the <Link href={PATHS.privacy}>privacy policy</Link> for details.
      </p>
      <button className="danger" disabled={busy} onClick={deleteAccount}>
        {busy ? 'Deleting…' : 'Delete Account'}
      </button>
      {error && <p className="error">{error}</p>}
    </div>
  )
}
