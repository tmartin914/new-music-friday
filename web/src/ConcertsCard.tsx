import { useCallback, useEffect, useState } from 'react'
import { useApi, type Concert, type ConcertRefresh, type Me } from './api'

type Props = {
  me: Me
  onNotice: (message: string) => void
}

export default function ConcertsCard({ me, onNotice }: Props) {
  const api = useApi()
  const [concerts, setConcerts] = useState<Concert[] | null>(null)
  const [refreshing, setRefreshing] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [now] = useState(() => Date.now())
  const isAdmin = me.roles.includes('ADMIN')

  const load = useCallback(
    () =>
      api<Concert[]>('/me/concerts')
        .then(setConcerts)
        .catch((e: Error) => setError(e.message)),
    [api],
  )

  // The list depends on the saved zip and radius.
  useEffect(() => {
    load()
  }, [load, me.zip, me.radiusMiles])

  const refresh = async () => {
    setError(null)
    setRefreshing(true)
    try {
      const result = await api<ConcertRefresh>('/admin/concerts/refresh', { method: 'POST' })
      onNotice(
        `Found ${result.concerts} upcoming US shows for ${result.artistsOnTicketmaster} of ${result.artistsChecked} artists` +
          (result.failures ? ` (${result.failures} failed)` : ''),
      )
      await load()
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setRefreshing(false)
    }
  }

  return (
    <div className="card concerts-card">
      <h2>Shows Near You</h2>
      {!me.zip ? (
        <p className="muted">
          Add your zip code in <a href="#settings">Settings</a> to see your artists' upcoming shows nearby.
        </p>
      ) : concerts === null ? (
        !error && <p className="muted">Loading…</p>
      ) : concerts.length === 0 ? (
        <p className="muted">
          No upcoming shows within {me.radiusMiles} miles of {me.zip}.
        </p>
      ) : (
        <>
          <p className="muted">
            Within {me.radiusMiles} miles of {me.zip}
          </p>
          <ul className="concerts">
            {concerts.map((concert) => (
              <ConcertRow key={concert.eventId} concert={concert} now={now} />
            ))}
          </ul>
        </>
      )}
      {isAdmin && (
        <button className="link-button" disabled={refreshing} onClick={refresh}>
          {refreshing ? 'Refreshing Shows…' : 'Refresh Shows From Ticketmaster'}
        </button>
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
        <strong>{concert.artistName}</strong>
        {concert.showName && <small className="muted">{concert.showName}</small>}
        <small className="muted">{details}</small>
        {onsale && (
          <small className="onsale">
            Tickets on sale{' '}
            {onsale.toLocaleString('en-US', { weekday: 'short', month: 'short', day: 'numeric', hour: 'numeric', minute: '2-digit' })}
          </small>
        )}
      </div>
      <a className="tickets" href={concert.url} target="_blank" rel="noreferrer">
        Tickets
      </a>
    </li>
  )
}

function formatTime(time: string): string {
  const [hours, minutes] = time.split(':').map(Number)
  return new Date(2000, 0, 1, hours, minutes).toLocaleTimeString('en-US', { hour: 'numeric', minute: '2-digit' })
}
