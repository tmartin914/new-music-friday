import type { SpotifyQuota } from '../api'
import { useApiGet } from '../useApiGet'
import { formatDateTime } from './format'

export default function SpotifyQuotaCard() {
  const { data: quota, error } = useApiGet<SpotifyQuota>('/admin/spotify-quota')

  if (!quota) return error ? <p className="error">{error}</p> : null

  const days = [...new Set(quota.calls.map((row) => row.day))]
  const endpoints = [...new Set(quota.calls.map((row) => row.endpoint))].sort()
  const cell = (day: string, endpoint: string) => quota.calls.find((row) => row.day === day && row.endpoint === endpoint)

  return (
    <div className="card admin-card">
      <h2>Spotify Quota</h2>
      {quota.pauses.length === 0 ? (
        <p className="muted slots">No endpoints are paused.</p>
      ) : (
        <ul className="requests">
          {quota.pauses.map((pause) => (
            <li key={pause.endpoint}>
              <div className="request-who">
                <strong>{pause.endpoint} is paused until {formatDateTime(pause.until)}</strong>
                {pause.reason && <small className="muted">{pause.reason}</small>}
              </div>
            </li>
          ))}
        </ul>
      )}
      {days.length > 0 && (
        <div className="table-scroll">
          <table className="admin-table">
            <thead>
              <tr>
                <th>Day (UTC)</th>
                {endpoints.map((endpoint) => (
                  <th key={endpoint}>{endpoint}</th>
                ))}
              </tr>
            </thead>
            <tbody>
              {days.map((day) => (
                <tr key={day}>
                  <td>{day}</td>
                  {endpoints.map((endpoint) => {
                    const row = cell(day, endpoint)
                    return (
                      <td key={endpoint}>
                        {row ? row.calls : '—'}
                        {row && row.rateLimited > 0 && <small className="error">{row.rateLimited} rate limited</small>}
                      </td>
                    )
                  })}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
  )
}
