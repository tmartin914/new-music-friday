import { useCallback, useEffect, useState } from 'react'
import { useApi, type AuditEntry } from '../api'
import { formatDateTime } from './format'

const PAGE_SIZE = 50

export default function AuditLogCard() {
  const api = useApi()
  const [entries, setEntries] = useState<AuditEntry[]>([])
  const [hasMore, setHasMore] = useState(false)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)

  const loadPage = useCallback(
    (before?: number) =>
      api<AuditEntry[]>(`/admin/audit?limit=${PAGE_SIZE}${before === undefined ? '' : `&before=${before}`}`)
        .then((page) => {
          setEntries((current) => (before === undefined ? page : [...current, ...page]))
          setHasMore(page.length === PAGE_SIZE)
        })
        .catch((e: Error) => setError(e.message))
        .finally(() => setLoading(false)),
    [api],
  )

  useEffect(() => {
    loadPage()
  }, [loadPage])

  return (
    <div className="card admin-card">
      <h2>Audit Log</h2>
      {entries.length === 0 && !loading && <p className="muted">Nothing recorded yet.</p>}
      <ul className="audit">
        {entries.map((entry) => (
          <li key={entry.id}>
            <div>
              <strong>{entry.action}</strong>
              <small className="muted"> · {formatDateTime(entry.at)}</small>
            </div>
            <small className="muted">
              by {entry.actor ?? 'system'}
              {entry.target && entry.target !== entry.actor && ` · for ${entry.target}`}
            </small>
            {(entry.before || entry.after) && (
              <small className="audit-change">
                {describe(entry.before)} → {describe(entry.after)}
              </small>
            )}
          </li>
        ))}
      </ul>
      {hasMore && (
        <button
          className="link-button"
          disabled={loading}
          onClick={() => {
            setLoading(true)
            loadPage(entries[entries.length - 1].id)
          }}
        >
          {loading ? 'Loading…' : 'Load More'}
        </button>
      )}
      {error && <p className="error">{error}</p>}
    </div>
  )
}

/** Renders a stored before/after state, e.g. {"flag":"concerts","enabled":true}, as "flag: concerts, enabled: true". */
function describe(state: string | null): string {
  if (!state) return 'none'
  try {
    return Object.entries(JSON.parse(state) as Record<string, unknown>)
      .map(([key, value]) => `${key}: ${String(value)}`)
      .join(', ')
  } catch {
    return state
  }
}
