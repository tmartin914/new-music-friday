import { useCallback } from 'react'
import { useAuth0 } from '@auth0/auth0-react'

export type Me = {
  id: number
  email: string
  name: string | null
  zip: string | null
  radiusMiles: number
  unsubscribed: boolean
  roles: string[]
}

/** Feature flag key to whether it's on for the current user. */
export type Flags = Record<string, boolean>

export type Settings = {
  zip: string | null
  radiusMiles: number
  emailsEnabled: boolean
}

export type Concert = {
  eventId: string
  artistName: string
  artistImageUrl: string | null
  showName: string | null
  url: string
  date: string
  time: string | null
  venue: string
  city: string | null
  onsaleAt: string | null
  distanceMiles: number
  emailed: boolean
}

export type MyConcerts = {
  concerts: Concert[]
  checkedAt: string | null
  nextCheckAt: string | null
}

export type ConcertCheck = {
  artistsChecked: number
  newNearby: number
  result: MyConcerts
}

export type ConcertRefresh = {
  artistsChecked: number
  artistsOnTicketmaster: number
  failures: number
  concerts: number
}

export type Artist = {
  spotifyId: string
  name: string
  imageUrl: string | null
  spotifyUrl: string
}

/** notice: set on a new follow whose releases can't be checked yet */
export type Subscription = Artist & { subscribedAt: string; notice: string | null }

export type SpotifyAccess = 'NONE' | 'PENDING' | 'APPROVED' | 'DENIED' | 'REVOKED'

export type SpotifyStatus = {
  access: SpotifyAccess
  connected: boolean
  needsReconnect: boolean
  displayName: string | null
  playlistUrl: string | null
  playlistTrackCount: number | null
  playlistBuiltAt: string | null
  updating: boolean
  /** null: unlimited */
  updateLimit: number | null
  updatesRemaining: number | null
  nextUpdateAt: string | null
  lastError: string | null
}

export type AccessRequest = {
  id: number
  userId: number
  email: string
  name: string | null
  status: 'PENDING' | 'APPROVED'
  requestedAt: string
  decidedAt: string | null
  connected: boolean
}

export type AccessOverview = {
  slotsUsed: number
  slotLimit: number
  requests: AccessRequest[]
}

export type AdminUser = {
  id: number
  email: string
  name: string | null
  zip: string | null
  radiusMiles: number
  emailsEnabled: boolean
  createdAt: string
  artistCount: number
  spotifyAccess: SpotifyAccess | null
  spotifyConnected: boolean
  needsReconnect: boolean
}

export type LimitInfo = {
  key: string
  description: string
  defaultMax: number
}

export type AdminUsers = {
  limits: LimitInfo[]
  users: AdminUser[]
  /** By user id, then limit key; null means unlimited. Admins are always unlimited. */
  limitOverrides: Record<number, Record<string, number | null>>
}

export type FlagState = {
  key: string
  description: string
  enabled: boolean
  /** User id to enabled. */
  overrides: Record<string, boolean>
}

export type AuditEntry = {
  id: number
  at: string
  action: string
  actor: string | null
  target: string | null
  before: string | null
  after: string | null
}

export type JobRun = {
  id: number
  runDate: string
  status: 'RUNNING' | 'SUCCEEDED' | 'FAILED'
  attempts: number
  startedAt: string
  finishedAt: string | null
  artistsChecked: number
  artistFailures: number
  playlistsBuilt: number
  playlistFailures: number
  emailsSent: number
  emailsFailed: number
  error: string | null
}

export type SpotifyQuota = {
  pauses: { endpoint: string; until: string; reason: string | null }[]
  calls: { day: string; endpoint: string; calls: number; rateLimited: number }[]
}

export const EMAIL_NOT_VERIFIED = 'https://new-music-friday/problems/email-not-verified'

/** A failed API call; `type` is the problem type URI when the API sent one. */
export class ApiError extends Error {
  readonly status: number
  readonly type: string | null

  constructor(message: string, status: number, type: string | null) {
    super(message)
    this.status = status
    this.type = type
  }
}

type ApiRequest = <T>(path: string, init?: { method?: string; body?: unknown }) => Promise<T>

/** The parts of an RFC 9457 problem body the app reads; any field may be missing. */
type Problem = { detail?: unknown; type?: unknown }

/** Auth0 errors when the cached session cannot be renewed (expired refresh token, stale cache, etc.). */
function needsFreshSignIn(e: unknown): boolean {
  if (!e || typeof e !== 'object') return false
  const error = (e as { error?: string }).error
  return (
    error === 'missing_refresh_token' ||
    error === 'invalid_grant' ||
    error === 'login_required' ||
    error === 'consent_required' ||
    error === 'interaction_required'
  )
}

let signingInAgain = false

export function useApi(): ApiRequest {
  const { getAccessTokenSilently, logout, loginWithRedirect } = useAuth0()

  return useCallback(
    async <T,>(path: string, init: { method?: string; body?: unknown } = {}): Promise<T> => {
      let token: string | undefined
      try {
        token = await getAccessTokenSilently()
      }
      catch (e) {
        if (!needsFreshSignIn(e) || signingInAgain) throw e
        signingInAgain = true
        await logout({ openUrl: false })
        await loginWithRedirect({
          appState: { returnTo: window.location.pathname + window.location.search },
        })
        throw e
      }
      if (!token) throw new Error('No access token')
      const response = await fetch(`${import.meta.env.VITE_API_URL}${path}`, {
        method: init.method ?? 'GET',
        headers: {
          Authorization: `Bearer ${token}`,
          ...(init.body === undefined ? {} : { 'Content-Type': 'application/json' }),
        },
        body: init.body === undefined ? undefined : JSON.stringify(init.body),
      })
      if (!response.ok) {
        const problem: Problem | null = await response.json().catch(() => null)
        throw new ApiError(
          typeof problem?.detail === 'string' ? problem.detail : `${response.status} ${response.statusText}`,
          response.status,
          typeof problem?.type === 'string' ? problem.type : null,
        )
      }
      const text = await response.text()
      return (text ? JSON.parse(text) : undefined) as T
    },
    [getAccessTokenSilently, logout, loginWithRedirect],
  )
}
