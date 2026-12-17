import { useEffect, useRef, useState } from 'react'
import { useApi, type SpotifyStatus } from './api'
import { useApiGet } from './useApiGet'
import PlaylistModal, { type PlaylistOutcome } from './PlaylistModal'

const BUILD_POLL_MS = 3000
const MODAL_POLL_MS = 1000
const BUILD_POLL_LIMIT = 60

type Props = {
  /** An admin turned off playlist building for now. */
  playlistsPaused: boolean
  onNotice: (message: string) => void
}

export default function SpotifyCard({ playlistsPaused, onNotice }: Props) {
  const api = useApi()
  const { data: status, error: loadError, reload: load } = useApiGet<SpotifyStatus>('/me/spotify')
  const [busy, setBusy] = useState(false)
  const [actionError, setError] = useState<string | null>(null)
  const error = actionError ?? loadError
  const [modal, setModal] = useState<ModalState | null>(null)
  const wasUpdating = useRef(false)

  // Builds run in the background (after connecting or clicking Update Playlist); poll until they finish.
  const waiting =
    status !== null &&
    status.connected &&
    !status.needsReconnect &&
    (status.updating || (!status.playlistUrl && !status.lastError))
  const pollMs = modal ? MODAL_POLL_MS : BUILD_POLL_MS
  const [gaveUp, setGaveUp] = useState(false)
  useEffect(() => {
    if (!waiting) return
    let polls = 0
    const timer = setInterval(() => {
      if (++polls <= BUILD_POLL_LIMIT) return void load()
      clearInterval(timer)
      setGaveUp(true)
    }, pollMs)
    return () => clearInterval(timer)
  }, [waiting, pollMs, load])

  useEffect(() => {
    if (!status) return
    if (wasUpdating.current && !status.updating && !modal) {
      onNotice(
        status.lastError
          ? `Playlist update failed: ${status.lastError}`
          : `Playlist updated with ${status.playlistTrackCount} ${trackWord(status.playlistTrackCount)}`,
      )
    }
    wasUpdating.current = status.updating
  }, [status, modal, onNotice])

  const run = async (action: () => Promise<unknown>) => {
    setError(null)
    setBusy(true)
    try {
      await action()
      await load()
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(false)
    }
  }

  const requestAccess = () =>
    run(async () => {
      await api('/me/spotify/access-request', { method: 'POST' })
      onNotice("Request sent. You'll get an email when it's approved.")
    })

  const connect = () =>
    run(async () => {
      const { url } = await api<{ url: string }>('/me/spotify/connect', { method: 'POST' })
      window.location.assign(url)
    })

  const update = async () => {
    if (!status) return
    setError(null)
    setGaveUp(false)
    setModal({ builtAt: status.playlistBuiltAt, creating: !status.playlistUrl, posted: false, error: null })
    try {
      await api('/me/spotify/playlist', { method: 'POST' })
      await load()
      setModal((m) => m && { ...m, posted: true })
    } catch (e) {
      setModal((m) => m && { ...m, posted: true, error: (e as Error).message })
    }
  }

  const outcome: PlaylistOutcome | null =
    !modal?.posted || !status
      ? null
      : modal.error
        ? { ok: false, error: modal.error }
        : status.updating
          ? gaveUp
            ? { ok: false, error: "This is taking longer than usual. It'll finish in the background; reload the page in a few minutes to see it." }
            : null
          : status.playlistBuiltAt !== modal.builtAt
            ? { ok: true, trackCount: status.playlistTrackCount ?? 0, playlistUrl: status.playlistUrl }
            : { ok: false, error: status.lastError ?? "The update didn't finish. Try again in a minute." }

  const disconnect = () =>
    run(async () => {
      if (!window.confirm('Disconnect Spotify? Your playlist stays in Spotify but will stop updating.')) return
      await api('/me/spotify', { method: 'DELETE' })
      onNotice('Spotify disconnected')
    })

  if (!status) return error ? <p className="error">{error}</p> : null

  return (
    <div className="card spotify-card">
      <h2>Spotify Playlist</h2>
      {status.connected ? (
        <Connected
          status={status}
          busy={busy}
          paused={playlistsPaused}
          onUpdate={update}
          onConnect={connect}
          onDisconnect={disconnect}
        />
      ) : (
        <NotConnected status={status} busy={busy} onRequest={requestAccess} onConnect={connect} />
      )}
      {error && <p className="error">{error}</p>}
      {modal && <PlaylistModal creating={modal.creating} outcome={outcome} onClose={() => setModal(null)} />}
    </div>
  )
}

type ModalState = {
  /** playlistBuiltAt before this update, to tell when a new build has finished. */
  builtAt: string | null
  creating: boolean
  /** The update request has returned. */
  posted: boolean
  error: string | null
}

type ConnectedProps = {
  status: SpotifyStatus
  busy: boolean
  paused: boolean
  onUpdate: () => void
  onConnect: () => void
  onDisconnect: () => void
}

function Connected({ status, busy, paused, onUpdate, onConnect, onDisconnect }: ConnectedProps) {
  if (status.needsReconnect) {
    return (
      <>
        <p>Spotify stopped accepting our access, so your playlist isn't updating. Reconnect to fix it.</p>
        <div className="actions">
          <button className="primary small" disabled={busy} onClick={onConnect}>
            Reconnect Spotify
          </button>
        </div>
        <AccountLine status={status} busy={busy} onDisconnect={onDisconnect} />
      </>
    )
  }

  return (
    <>
      {status.playlistUrl ? (
        <p>
          Your private <strong>New Music Friday</strong> playlist has {status.playlistTrackCount}{' '}
          {trackWord(status.playlistTrackCount)} from the last 30 days. It's rebuilt every Friday.
        </p>
      ) : status.updating || !status.lastError ? (
        <p className="muted">Building your playlist…</p>
      ) : (
        <p className="error">The last playlist update failed: {status.lastError}</p>
      )}
      <div className="actions">
        {status.playlistUrl && (
          <a className="primary small" href={status.playlistUrl} target="_blank" rel="noreferrer">
            Open Playlist
          </a>
        )}
        <button
          className="secondary small"
          disabled={busy || paused || status.updating || status.updatesRemaining === 0}
          onClick={onUpdate}
        >
          {status.updating ? 'Updating…' : 'Update Playlist'}
        </button>
      </div>
      <AccountLine status={status} busy={busy} onDisconnect={onDisconnect} />
      <p className="muted allowance">
        {paused ? 'Playlist updates are paused right now. Your playlist keeps its current tracks.' : allowanceText(status)}
      </p>
    </>
  )
}

function allowanceText(status: SpotifyStatus): string {
  if (status.updateLimit === null || status.updatesRemaining === null) return 'Unlimited updates'
  if (status.updateLimit === 0) return 'Playlist updates are turned off for your account. It still updates every Friday.'
  if (status.updatesRemaining > 0) {
    return `${status.updatesRemaining} of ${status.updateLimit} updates left (each one comes back 24 hours after you use it)`
  }
  const next = status.nextUpdateAt
    ? new Date(status.nextUpdateAt).toLocaleString([], { weekday: 'short', hour: 'numeric', minute: '2-digit' })
    : null
  return next ? `No updates left. Next one available ${next}.` : 'No updates left'
}

function trackWord(count: number | null): string {
  return count === 1 ? 'track' : 'tracks'
}

function AccountLine({ status, busy, onDisconnect }: Pick<ConnectedProps, 'status' | 'busy' | 'onDisconnect'>) {
  return (
    <div className="spotify-account">
      {status.displayName && <span>Connected as {status.displayName}</span>}
      <button className="link-button" disabled={busy} onClick={onDisconnect}>
        Disconnect
      </button>
    </div>
  )
}

type NotConnectedProps = {
  status: SpotifyStatus
  busy: boolean
  onRequest: () => void
  onConnect: () => void
}

function NotConnected({ status, busy, onRequest, onConnect }: NotConnectedProps) {
  switch (status.access) {
    case 'APPROVED':
      return (
        <>
          <p>You're approved. Connect Spotify and we'll keep a private playlist of your artists' new releases.</p>
          <button className="primary small" disabled={busy} onClick={onConnect}>
            Connect Spotify
          </button>
        </>
      )
    case 'PENDING':
      return <p className="muted">Request sent. You'll get an email when it's approved.</p>
    case 'DENIED':
    case 'REVOKED':
      return <p className="muted">Spotify playlists aren't available for your account right now.</p>
    default:
      return (
        <>
          <p>
            Get a private playlist in your Spotify with every new track from the artists you follow. Spaces are limited,
            so it starts with a request.
          </p>
          <button className="primary small" disabled={busy} onClick={onRequest}>
            Request a Spotify Playlist
          </button>
        </>
      )
  }
}
