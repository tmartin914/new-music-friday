import { useState } from 'react'
import { useAuth0 } from '@auth0/auth0-react'

const CHECKING_KEY = 'nmf.verify-check'

export default function VerifyEmail() {
  const { user, loginWithRedirect, logout } = useAuth0()
  // Set before the redirect below; if it's still here, the redirect came back still unverified.
  const [stillUnverified] = useState(() => {
    const checked = sessionStorage.getItem(CHECKING_KEY) !== null
    sessionStorage.removeItem(CHECKING_KEY)
    return checked
  })
  const [checking, setChecking] = useState(false)

  // Tokens issued before verification don't carry the email; Auth0 reuses its session, so this returns without a prompt.
  const recheck = () => {
    setChecking(true)
    sessionStorage.setItem(CHECKING_KEY, '1')
    loginWithRedirect({ appState: { returnTo: window.location.pathname } })
  }

  return (
    <div className="centered">
      <h1>Check Your Email</h1>
      <p className="tagline">
        We sent a verification link to {user?.email ?? 'your email address'}. Click it, then come back here.
      </p>
      <button className="primary" onClick={recheck} disabled={checking}>
        {checking ? 'Checking…' : "I've Verified My Email"}
      </button>
      {stillUnverified && (
        <p className="error">Not verified yet. Check your inbox and spam folder for the link.</p>
      )}
      <p>
        <button
          className="link-button"
          onClick={() => logout({ logoutParams: { returnTo: window.location.origin } })}
        >
          Use a Different Account
        </button>
      </p>
    </div>
  )
}
