import { useState } from 'react'
import { useApi, type AccessOverview, type AccessRequest } from '../api'
import { useApiGet } from '../useApiGet'
import type { NoticeProps } from './format'

export default function SpotifyAccessCard({ onNotice }: NoticeProps) {
  const api = useApi()
  const { data: overview, error: loadError, setData: setOverview } = useApiGet<AccessOverview>('/admin/spotify-access')
  const [busyId, setBusyId] = useState<number | null>(null)
  const [error, setError] = useState<string | null>(null)

  const decide = async (request: AccessRequest, action: 'approve' | 'deny' | 'revoke') => {
    const who = request.name ?? request.email
    if (action === 'approve' && !window.confirm(`Have you added ${request.email} under User Management in the Spotify developer dashboard?`)) return
    if (action === 'revoke' && !window.confirm(`Revoke Spotify access for ${who}? Their playlist stops updating.`)) return
    setError(null)
    setBusyId(request.id)
    try {
      setOverview(await api<AccessOverview>(`/admin/spotify-access/${request.id}/${action}`, { method: 'POST' }))
      if (action === 'revoke') onNotice(`Revoked ${who}. Also remove ${request.email} from the Spotify dashboard.`)
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusyId(null)
    }
  }

  const shownError = error ?? loadError
  if (!overview) return shownError ? <p className="error">{shownError}</p> : null

  return (
    <div className="card admin-card">
      <h2>Spotify Access</h2>
      <p className="muted slots">
        {overview.slotsUsed} of {overview.slotLimit} slots used
      </p>
      {overview.requests.length === 0 && <p className="muted">No requests yet.</p>}
      <ul className="requests">
        {overview.requests.map((request) => (
          <li key={request.id}>
            <div className="request-who">
              <strong>{request.name ?? request.email}</strong>
              <small className="muted">
                {request.email} ·{' '}
                {request.status === 'PENDING' ? 'Pending' : request.connected ? 'Connected' : 'Approved, Not Connected'}
              </small>
            </div>
            {request.status === 'PENDING' ? (
              <>
                <button className="approve" disabled={busyId === request.id} onClick={() => decide(request, 'approve')}>
                  Approve
                </button>
                <button className="danger" disabled={busyId === request.id} onClick={() => decide(request, 'deny')}>
                  Deny
                </button>
              </>
            ) : (
              <button className="danger" disabled={busyId === request.id} onClick={() => decide(request, 'revoke')}>
                Revoke
              </button>
            )}
          </li>
        ))}
      </ul>
      {shownError && <p className="error">{shownError}</p>}
    </div>
  )
}
