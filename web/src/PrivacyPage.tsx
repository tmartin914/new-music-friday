import Link from './Link'
import { PATHS } from './router'

const UPDATED = 'December 6, 2026'

export default function PrivacyPage() {
  return (
    <main className="privacy">
      <h1>Privacy Policy</h1>
      <div className="intro">
        <Link className="back-link" href={PATHS.home}>
          Back to New Music Friday
        </Link>
      </div>
      <article className="card">
        <p className="muted">Last updated {UPDATED}</p>
        <p>
          New Music Friday is a small personal project that emails you new releases from the artists you follow and,
          if you want, keeps a private Spotify playlist of them. This page explains what it stores and why. It doesn't
          show ads, sell or share your data, or use analytics or tracking.
        </p>

        <h2>What We Store</h2>
        <ul>
          <li>
            <strong>Your account:</strong> the email address and name from your sign-in (email and password, or
            Google), and whether you get the weekly email.
          </li>
          <li>
            <strong>Your artists:</strong> the Spotify artists you follow here.
          </li>
          <li>
            <strong>Your location, if you add it:</strong> a zip code and distance, used only to find shows near you. We
            never ask for your precise location.
          </li>
          <li>
            <strong>Spotify, if you connect it:</strong> your Spotify user ID and display name, an encrypted token that
            lets us update your playlist, and the playlist's link. We ask only for permission to read and change your
            private playlists, and we only ever touch the one New Music Friday playlist we create.
          </li>
          <li>
            <strong>Activity records:</strong> which weekly emails and show alerts we sent you, and when you used
            limited features like updating your playlist, so daily limits work.
          </li>
        </ul>

        <h2>Services We Use</h2>
        <ul>
          <li>
            <strong>Auth0</strong> handles sign-in, including Google sign-in. If you sign in with Google, we receive
            only your name and email address.
          </li>
          <li>
            <strong>Spotify</strong> provides artist and release data, and hosts your playlist if you connect.
          </li>
          <li>
            <strong>Ticketmaster</strong> provides concert listings. We send it artist names, never anything about you.
          </li>
          <li>
            <strong>Gmail</strong> sends our emails.
          </li>
          <li>
            <strong>Render, Neon and Cloudflare</strong> host the server, the database and this website. Like any web
            host, they may log basic request details such as IP addresses.
          </li>
        </ul>

        <h2>Your Browser</h2>
        <p>
          This site keeps your sign-in session in your browser's local storage, along with a note if you skipped the zip
          code prompt. It uses no advertising or tracking cookies.
        </p>

        <h2>Deleting Your Data</h2>
        <p>
          You can stop the weekly email anytime from Settings or the unsubscribe link in any email. To delete everything
          we store about you, use Delete Account in Settings. It takes effect immediately. Your sign-in itself stays with
          Auth0, so signing in again starts a new, empty account; reply to any email if you want that removed too. Your
          New Music Friday
          playlist stays in your Spotify for you to keep or delete, and you can remove our access to Spotify at{' '}
          <a href="https://www.spotify.com/account/apps/" target="_blank" rel="noreferrer">
            spotify.com/account/apps
          </a>
          .
        </p>

        <h2>Questions</h2>
        <p>Reply to any New Music Friday email and it comes straight to the person who runs it.</p>
      </article>
    </main>
  )
}
