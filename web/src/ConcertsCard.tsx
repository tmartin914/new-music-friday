import { useEffect, useState } from 'react'
import { useApi, type Concert, type ConcertCheck, type Me, type MyConcerts } from './api'
import Link from './Link'
import { PATHS } from './router'

const CLOCK_TICK_MS = 30_000

type Props = {
  me: Me
  onNotice: (message: string) => void
}

export default function ConcertsCard({ me, onNotice }: Props) {
  const api = useApi()
  const [data, setData] = useState<MyConcerts | null>(null)
  const [checking, setChecking] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [now, setNow] = useState(() => Date.now())

  // The list depends on the saved zip and radius; a slow response for an earlier area mustn't overwrite a newer one.
  useEffect(() => {
    let current = true
    api<MyConcerts>('/me/concerts')
      .then((concerts) => current && setData(concerts))
      .catch((e: Error) => current && setError(e.message))
    return () => {
      current = false
    }
  }, [api, me.zip, me.radiusMiles])

  // Keeps "checked … ago" and the check cooldown current without a reload.
  useEffect(() => {
    const timer = setInterval(() => setNow(Date.now()), CLOCK_TICK_MS)
    return () => clearInterval(timer)
  }, [])

  const check = async () => {
    setError(null)
    setChecking(true)
    try {
      const result = await api<ConcertCheck>('/me/concerts/check', { method: 'POST' })
      setData(result.result)
      setNow(Date.now())
      const found =
        result.newNearby === 0
          ? 'nothing new near you'
          : `${result.newNearby} new show${result.newNearby === 1 ? '' : 's'} near you`
      onNotice(`Checked ${result.artistsChecked} artists: ${found}`)
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setChecking(false)
    }
  }

  const area = `${me.radiusMiles} miles of ${me.zip}`
  const nextCheckAt = data?.nextCheckAt ? Date.parse(data.nextCheckAt) : null
  const canCheck = nextCheckAt === null || nextCheckAt <= now

  return (
    <div className="card concerts-card">
      <h2>Shows Near You</h2>
      {!me.zip ? (
        <p className="muted">
          Add your zip code in <Link href={PATHS.settings}>Settings</Link> to see your artists' upcoming shows nearby.
        </p>
      ) : data === null ? (
        !error && <p className="muted">Loading…</p>
      ) : (
        <>
          <p className="muted concerts-meta">
            Within {area} · <Link href={PATHS.settings}>Change</Link>
            {data.checkedAt && <> · Checked {timeAgo(Date.parse(data.checkedAt), now)}</>}
          </p>
          {data.concerts.length === 0 ? (
            <p className="muted">
              No shows within {area} right now. New ones show up here and in your Friday email.
            </p>
          ) : (
            <ul className="concerts">
              {data.concerts.map((concert) => (
                <ConcertRow key={concert.eventId} concert={concert} now={now} />
              ))}
            </ul>
          )}
          <div className="actions">
            <button className="secondary small" onClick={check} disabled={checking || !canCheck}>
              {checking ? 'Checking…' : 'Check for New Shows'}
            </button>
            {checking && <small className="muted">This can take up to a minute.</small>}
            {!checking && !canCheck && nextCheckAt !== null && (
              <small className="muted">You can check again {timeUntil(nextCheckAt, now)}.</small>
            )}
          </div>
        </>
      )}
      {error && <p className="error">{error}</p>}
    </div>
  )
}

function ConcertRow({ concert, now }: { concert: Concert; now: number }) {
  const date = new Date(`${concert.date}T00:00:00`)
  const details = [concert.venue, concert.city, concert.time && formatTime(concert.time), `${concert.distanceMiles} mi`]
    .filter(Boolean)
    .join(' · ')
  const onsale = concert.onsaleAt && Date.parse(concert.onsaleAt) > now ? new Date(concert.onsaleAt) : null

  return (
    <li>
      <div className="concert-date">
        <span className="month">{date.toLocaleDateString('en-US', { month: 'short' })}</span>
        <span className="day">{date.getDate()}</span>
        <span className="weekday">{date.toLocaleDateString('en-US', { weekday: 'short' })}</span>
      </div>
      <div className="concert-info">
        <strong>
          {concert.artistName}
          {!concert.emailed && <span className="badge new">New</span>}
        </strong>
        {concert.showName && <small className="muted">{concert.showName}</small>}
        <small className="muted">{details}</small>
        {onsale && (
          <small className="onsale">
            Tickets on sale{' '}
            {onsale.toLocaleString('en-US', { weekday: 'short', month: 'short', day: 'numeric', hour: 'numeric', minute: '2-digit' })}
          </small>
        )}
      </div>
      <a
        className="tickets"
        href={concert.url}
        target="_blank"
        rel="noreferrer"
        aria-label={`Tickets for ${concert.artistName} on ${date.toLocaleDateString('en-US', { month: 'short', day: 'numeric' })}`}
      >
        Tickets
      </a>
    </li>
  )
}

function formatTime(time: string): string {
  const [hours, minutes] = time.split(':').map(Number)
  return new Date(2000, 0, 1, hours, minutes).toLocaleTimeString('en-US', { hour: 'numeric', minute: '2-digit' })
}

function timeAgo(then: number, now: number): string {
  const minutes = Math.max(0, Math.round((now - then) / 60_000))
  if (minutes < 1) return 'just now'
  if (minutes < 60) return `${minutes} minute${minutes === 1 ? '' : 's'} ago`
  const hours = Math.round(minutes / 60)
  if (hours < 24) return `${hours} hour${hours === 1 ? '' : 's'} ago`
  return new Date(then).toLocaleDateString('en-US', { weekday: 'long', month: 'short', day: 'numeric' })
}

function timeUntil(then: number, now: number): string {
  const minutes = Math.max(1, Math.ceil((then - now) / 60_000))
  if (minutes < 60) return `in ${minutes} minute${minutes === 1 ? '' : 's'}`
  const hours = Math.ceil(minutes / 60)
  return `in ${hours} hour${hours === 1 ? '' : 's'}`
}
