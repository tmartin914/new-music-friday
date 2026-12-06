import { useState } from 'react'
import { useApi, type ConcertRefresh } from '../api'
import type { NoticeProps } from './format'

export default function ShowsRefreshCard({ onNotice }: NoticeProps) {
  const api = useApi()
  const [refreshing, setRefreshing] = useState(false)
  const [result, setResult] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)

  const refresh = async () => {
    setError(null)
    setRefreshing(true)
    try {
      const r = await api<ConcertRefresh>('/admin/concerts/refresh', { method: 'POST' })
      const summary =
        `Checked ${r.artistsChecked} artists (${r.artistsOnTicketmaster} on Ticketmaster): ` +
        `${r.concerts} upcoming US shows` +
        (r.failures ? `, ${r.failures} failed` : '')
      setResult(summary)
      onNotice('Shows refreshed')
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setRefreshing(false)
    }
  }

  return (
    <div className="card admin-card">
      <h2>Shows</h2>
      <p className="muted slots">
        The weekly run refreshes every followed artist's shows from Ticketmaster before sending emails. This does it now,
        for all users.
      </p>
      <button className="secondary small" onClick={refresh} disabled={refreshing}>
        {refreshing ? 'Refreshing…' : 'Refresh All Shows'}
      </button>
      {result && <p className="muted">{result}</p>}
      {error && <p className="error">{error}</p>}
    </div>
  )
}
