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

export type Subscription = Artist & { subscribedAt: string }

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
  updateLimit: number
  updatesRemaining: number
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

export type ApiRequest = <T>(path: string, init?: { method?: string; body?: unknown }) => Promise<T>

export function useApi(): ApiRequest {
  const { getAccessTokenSilently } = useAuth0()

  return useCallback(
    async <T,>(path: string, init: { method?: string; body?: unknown } = {}): Promise<T> => {
      const token = await getAccessTokenSilently()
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
        const problem = await response.json().catch(() => null)
        throw new Error(problem?.detail ?? `${response.status} ${response.statusText}`)
      }
      const text = await response.text()
      return (text ? JSON.parse(text) : undefined) as T
    },
    [getAccessTokenSilently],
  )
}
