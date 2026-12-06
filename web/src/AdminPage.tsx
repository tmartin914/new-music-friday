import { useCallback, useEffect, useState } from 'react'
import {
  useApi,
  type AdminUser,
  type AdminUsers,
  type AuditEntry,
  type ConcertRefresh,
  type LimitInfo,
  type FlagState,
  type JobRun,
  type SpotifyQuota,
} from './api'
import AccessAdmin from './AccessAdmin'

const AUDIT_PAGE_SIZE = 50

type NoticeProps = { onNotice: (message: string) => void }

export default function AdminPage({ onNotice }: NoticeProps) {
  return (
    <div className="stack admin-page">
      <AccessAdmin onNotice={onNotice} />
      <UsersAndFlags onNotice={onNotice} />
      <JobRuns />
      <ShowsRefresh onNotice={onNotice} />
      <SpotifyQuotaCard />
      <AuditLog />
    </div>
  )
}

function formatDateTime(iso: string): string {
  return new Date(iso).toLocaleString([], { month: 'short', day: 'numeric', hour: 'numeric', minute: '2-digit' })
}

/** Users table plus flag switches, since per-user flag overrides live in the table. */
function UsersAndFlags({ onNotice }: NoticeProps) {
  const api = useApi()
  const [users, setUsers] = useState<AdminUsers | null>(null)
  const [flags, setFlags] = useState<FlagState[] | null>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const load = useCallback(
    () =>
      Promise.all([api<AdminUsers>('/admin/users'), api<FlagState[]>('/admin/flags')])
        .then(([users, flags]) => {
          setUsers(users)
          setFlags(flags)
        })
        .catch((e: Error) => setError(e.message)),
    [api],
  )

  useEffect(() => {
    load()
  }, [load])

  const change = async (action: () => Promise<unknown>, message: string) => {
    setError(null)
    setBusy(true)
    try {
      await action()
      await load()
      onNotice(message)
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(false)
    }
  }

  const setGlobal = (flag: FlagState, enabled: boolean) =>
    change(
      () => api(`/admin/flags/${flag.key}`, { method: 'PUT', body: { enabled } }),
      `${flag.key} turned ${enabled ? 'on' : 'off'} for everyone without an override`,
    )

  const setOverride = (flag: FlagState, user: AdminUser, value: string) =>
    change(
      () =>
        value === 'default'
          ? api(`/admin/flags/${flag.key}/overrides/${user.id}`, { method: 'DELETE' })
          : api(`/admin/flags/${flag.key}/overrides/${user.id}`, { method: 'PUT', body: { enabled: value === 'on' } }),
      `${flag.key} for ${user.email}: ${value}`,
    )

  const setLimit = (limit: LimitInfo, user: AdminUser, value: string) =>
    change(
      () =>
        value === 'default'
          ? api(`/admin/users/${user.id}/limits/${limit.key}`, { method: 'DELETE' })
          : api(`/admin/users/${user.id}/limits/${limit.key}`, {
              method: 'PUT',
              body: { max: value === 'unlimited' ? null : Number(value) },
            }),
      `${limit.description} for ${user.email}: ${value}`,
    )

  if (!users || !flags) return error ? <p className="error">{error}</p> : null

  return (
    <>
      <div className="card admin-card">
        <h2>Feature Flags</h2>
        <p className="muted slots">The global setting applies to everyone without an override in the users table.</p>
        <ul className="requests">
          {flags.map((flag) => (
            <li key={flag.key}>
              <div className="request-who">
                <strong>{flag.key}</strong>
                <small className="muted">
                  {flag.description}
                  {Object.keys(flag.overrides).length > 0 &&
                    ` · ${Object.keys(flag.overrides).length} override${Object.keys(flag.overrides).length === 1 ? '' : 's'}`}
                </small>
              </div>
              <label className="toggle">
                <input
                  type="checkbox"
                  checked={flag.enabled}
                  disabled={busy}
                  onChange={(e) => setGlobal(flag, e.target.checked)}
                />
                {flag.enabled ? 'On' : 'Off'}
              </label>
            </li>
          ))}
        </ul>
        {error && <p className="error">{error}</p>}
      </div>

      <div className="card admin-card">
        <h2>Users</h2>
        <p className="muted slots">
          {users.users.length} user{users.users.length === 1 ? '' : 's'}. Limits apply to everyone without an override;
          admins are never limited.
        </p>
        <div className="table-scroll">
          <table className="admin-table">
            <thead>
              <tr>
                <th>User</th>
                <th>Artists</th>
                <th>Email</th>
                <th>Zip</th>
                <th>Spotify</th>
                {users.limits.map((limit) => (
                  <th key={limit.key} title={limit.description}>
                    {limit.key}
                  </th>
                ))}
                {flags.map((flag) => (
                  <th key={flag.key}>{flag.key}</th>
                ))}
              </tr>
            </thead>
            <tbody>
              {users.users.map((user) => (
                <tr key={user.id}>
                  <td>
                    <strong>{user.name ?? user.email}</strong>
                    <small className="muted">
                      {user.email} · joined {new Date(user.createdAt).toLocaleDateString()}
                    </small>
                  </td>
                  <td>{user.artistCount}</td>
                  <td>{user.emailsEnabled ? 'On' : 'Off'}</td>
                  <td>{user.zip ? `${user.zip} (${user.radiusMiles} mi)` : '—'}</td>
                  <td>{spotifyLabel(user)}</td>
                  {users.limits.map((limit) => {
                    const overrides = users.limitOverrides[user.id] ?? {}
                    const value = !(limit.key in overrides)
                      ? 'default'
                      : overrides[limit.key] === null
                        ? 'unlimited'
                        : String(overrides[limit.key])
                    const choices = limitChoices(limit.defaultMax, value)
                    return (
                      <td key={limit.key}>
                        <select value={value} disabled={busy} onChange={(e) => setLimit(limit, user, e.target.value)}>
                          <option value="default">Default ({limit.defaultMax})</option>
                          <option value="unlimited">Unlimited</option>
                          {choices.map((n) => (
                            <option key={n} value={n}>
                              {n === 0 ? 'None' : n}
                            </option>
                          ))}
                        </select>
                      </td>
                    )
                  })}
                  {flags.map((flag) => {
                    const override = flag.overrides[user.id]
                    return (
                      <td key={flag.key}>
                        <select
                          value={override === undefined ? 'default' : override ? 'on' : 'off'}
                          disabled={busy}
                          onChange={(e) => setOverride(flag, user, e.target.value)}
                        >
                          <option value="default">Default ({flag.enabled ? 'On' : 'Off'})</option>
                          <option value="on">On</option>
                          <option value="off">Off</option>
                        </select>
                      </td>
                    )
                  })}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </>
  )
}

/** None, fractions and multiples of the default, plus the current override if it's something else. */
function limitChoices(defaultMax: number, current: string): number[] {
  const choices = new Set([0, 1, Math.ceil(defaultMax / 2), defaultMax * 2, defaultMax * 5])
  const currentMax = Number(current)
  if (Number.isInteger(currentMax)) choices.add(currentMax)
  return [...choices].sort((a, b) => a - b)
}

function spotifyLabel(user: AdminUser): string {
  if (user.spotifyConnected) return user.needsReconnect ? 'Needs Reconnect' : 'Connected'
  switch (user.spotifyAccess) {
    case 'APPROVED':
      return 'Approved'
    case 'PENDING':
      return 'Pending'
    case 'DENIED':
      return 'Denied'
    case 'REVOKED':
      return 'Revoked'
    default:
      return '—'
  }
}

function JobRuns() {
  const api = useApi()
  const [runs, setRuns] = useState<JobRun[] | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    api<JobRun[]>('/admin/job-runs')
      .then(setRuns)
      .catch((e: Error) => setError(e.message))
  }, [api])

  if (!runs) return error ? <p className="error">{error}</p> : null

  return (
    <div className="card admin-card">
      <h2>Weekly Runs</h2>
      {runs.length === 0 ? (
        <p className="muted">No runs yet.</p>
      ) : (
        <div className="table-scroll">
          <table className="admin-table">
            <thead>
              <tr>
                <th>Date</th>
                <th>Status</th>
                <th>Artists</th>
                <th>Playlists</th>
                <th>Emails</th>
                <th>Finished</th>
              </tr>
            </thead>
            <tbody>
              {runs.map((run) => (
                <tr key={run.id}>
                  <td>{run.runDate}</td>
                  <td>
                    <span className={`badge ${run.status.toLowerCase()}`}>{statusLabel(run.status)}</span>
                    {run.attempts > 1 && <small className="muted">{run.attempts} attempts</small>}
                    {run.error && <small className="error">{run.error}</small>}
                  </td>
                  <td>{withFailures(run.artistsChecked, run.artistFailures)}</td>
                  <td>{withFailures(run.playlistsBuilt, run.playlistFailures)}</td>
                  <td>{withFailures(run.emailsSent, run.emailsFailed)}</td>
                  <td>{run.finishedAt ? formatDateTime(run.finishedAt) : '—'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
  )
}

function ShowsRefresh({ onNotice }: NoticeProps) {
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

function statusLabel(status: JobRun['status']): string {
  return { RUNNING: 'Running', SUCCEEDED: 'Succeeded', FAILED: 'Failed' }[status]
}

function withFailures(count: number, failures: number): string {
  return failures > 0 ? `${count} (${failures} failed)` : String(count)
}

function SpotifyQuotaCard() {
  const api = useApi()
  const [quota, setQuota] = useState<SpotifyQuota | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    api<SpotifyQuota>('/admin/spotify-quota')
      .then(setQuota)
      .catch((e: Error) => setError(e.message))
  }, [api])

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

function AuditLog() {
  const api = useApi()
  const [entries, setEntries] = useState<AuditEntry[]>([])
  const [hasMore, setHasMore] = useState(false)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)

  const loadPage = useCallback(
    (before?: number) =>
      api<AuditEntry[]>(`/admin/audit?limit=${AUDIT_PAGE_SIZE}${before === undefined ? '' : `&before=${before}`}`)
        .then((page) => {
          setEntries((current) => (before === undefined ? page : [...current, ...page]))
          setHasMore(page.length === AUDIT_PAGE_SIZE)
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
