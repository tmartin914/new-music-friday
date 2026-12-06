import { useEffect, useRef, useState, type CSSProperties } from 'react'

const STEPS = ['Connecting to Spotify', 'Gathering New Releases', 'Updating Playlist']
const STEP_MS = 1200
const FINISH_STEP_MS = 300
const CONFETTI_COLORS = ['#1db954', '#191414', '#1ed760', '#b3b3b3']
const CONFETTI_PIECES = 90

export type PlaylistOutcome =
  | { ok: true; trackCount: number; playlistUrl: string | null }
  | { ok: false; error: string }

type Props = {
  /** The user has no playlist yet, so this build creates it. */
  creating: boolean
  /** null while the build is still running. */
  outcome: PlaylistOutcome | null
  onClose: () => void
}

export default function PlaylistModal({ creating, outcome, onClose }: Props) {
  const [step, setStep] = useState(0)
  const finished = step >= STEPS.length

  useEffect(() => {
    if (finished || (!outcome && step >= STEPS.length - 1)) return
    const timer = setTimeout(() => setStep((s) => s + 1), outcome ? FINISH_STEP_MS : STEP_MS)
    return () => clearTimeout(timer)
  }, [step, outcome, finished])

  const dialog = useRef<HTMLDivElement>(null)

  // Closing mid-build is fine: the build carries on and the card reports how it went.
  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if (event.key === 'Escape') onClose()
      else if (event.key === 'Tab') keepFocusInside(dialog.current, event)
    }
    document.addEventListener('keydown', onKey)
    return () => document.removeEventListener('keydown', onKey)
  }, [onClose])

  useEffect(() => {
    const opener = document.activeElement instanceof HTMLElement ? document.activeElement : null
    dialog.current?.focus()
    return () => opener?.focus()
  }, [])

  return (
    <div className="modal-backdrop">
      {finished && outcome?.ok && <Confetti />}
      <div
        ref={dialog}
        className="modal"
        role="dialog"
        aria-modal="true"
        aria-labelledby="playlist-modal-title"
        tabIndex={-1}
      >
        {!finished || !outcome ? (
          <>
            <h3 id="playlist-modal-title">{creating ? 'Creating' : 'Updating'} Your Playlist</h3>
            <ol className="stages" style={{ '--progress': `${(Math.min(step, STEPS.length - 1) / (STEPS.length - 1)) * 100}%` } as CSSProperties}>
              {STEPS.map((label, i) => (
                <li key={label} className={i < step ? 'done' : i === step ? 'active' : undefined}>
                  <span className="dot">{i < step ? '✓' : i + 1}</span>
                  <span className="label">{label}</span>
                </li>
              ))}
            </ol>
          </>
        ) : outcome.ok ? (
          <>
            <div className="modal-icon ok">✓</div>
            <h3 id="playlist-modal-title">Playlist {creating ? 'Created' : 'Updated'}</h3>
            <p>
              Your <strong>New Music Friday</strong> playlist has {outcome.trackCount}{' '}
              {outcome.trackCount === 1 ? 'track' : 'tracks'} from the last 30 days. Happy listening!
            </p>
            <div className="modal-actions">
              {outcome.playlistUrl && (
                <a className="primary small" href={outcome.playlistUrl} target="_blank" rel="noreferrer">
                  Open in Spotify
                </a>
              )}
              <button className="secondary small" onClick={onClose}>
                Close
              </button>
            </div>
          </>
        ) : (
          <>
            <div className="modal-icon failed">✕</div>
            <h3 id="playlist-modal-title">Something Went Wrong</h3>
            <p>{outcome.error}</p>
            <div className="modal-actions">
              <button className="secondary small" onClick={onClose}>
                Close
              </button>
            </div>
          </>
        )}
      </div>
    </div>
  )
}

/** Wraps Tab and Shift+Tab around the dialog's controls, so focus never reaches the page behind it. */
function keepFocusInside(dialog: HTMLElement | null, event: KeyboardEvent) {
  if (!dialog) return
  const controls = Array.from(dialog.querySelectorAll<HTMLElement>('a[href], button:not(:disabled)'))
  const first = controls[0]
  const last = controls[controls.length - 1]
  const active = document.activeElement
  if (!first || !last) {
    event.preventDefault()
    dialog.focus()
  } else if (event.shiftKey && (active === first || active === dialog)) {
    event.preventDefault()
    last.focus()
  } else if (!event.shiftKey && (active === last || !dialog.contains(active))) {
    event.preventDefault()
    first.focus()
  }
}

function Confetti() {
  const [pieces] = useState(() =>
    Array.from({ length: CONFETTI_PIECES }, (_, i) => ({
      left: Math.random() * 100,
      delay: Math.random() * 0.8,
      duration: 2.2 + Math.random() * 1.6,
      drift: (Math.random() - 0.5) * 160,
      spin: 360 + Math.random() * 720,
      color: CONFETTI_COLORS[i % CONFETTI_COLORS.length],
    })),
  )
  return (
    <div className="confetti" aria-hidden="true">
      {pieces.map((p, i) => (
        <span
          key={i}
          style={
            {
              left: `${p.left}%`,
              background: p.color,
              animationDelay: `${p.delay}s`,
              animationDuration: `${p.duration}s`,
              '--drift': `${p.drift}px`,
              '--spin': `${p.spin}deg`,
            } as CSSProperties
          }
        />
      ))}
    </div>
  )
}
