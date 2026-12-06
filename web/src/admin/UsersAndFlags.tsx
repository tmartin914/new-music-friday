import { useState } from 'react'
import { useApi, type AdminUser, type AdminUsers, type FlagState, type LimitInfo } from '../api'
import { useApiGet } from '../useApiGet'
import type { NoticeProps } from './format'

/** Users table plus flag switches, since per-user flag overrides live in the table. */
export default function UsersAndFlags({ onNotice }: NoticeProps) {
  const api = useApi()
  const usersGet = useApiGet<AdminUsers>('/admin/users')
  const flagsGet = useApiGet<FlagState[]>('/admin/flags')
  const [busy, setBusy] = useState(false)
  const [actionError, setActionError] = useState<string | null>(null)
  const users = usersGet.data
  const flags = flagsGet.data
  const error = actionError ?? usersGet.error ?? flagsGet.error

  const change = async (action: () => Promise<unknown>, message: string) => {
    setActionError(null)
    setBusy(true)
    try {
      await action()
      await Promise.all([usersGet.reload(), flagsGet.reload()])
      onNotice(message)
    } catch (e) {
      setActionError((e as Error).message)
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
                        <select
                          value={value}
                          disabled={busy}
                          aria-label={`${limit.description} for ${user.email}`}
                          onChange={(e) => setLimit(limit, user, e.target.value)}
                        >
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
                          aria-label={`${flag.key} for ${user.email}`}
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
