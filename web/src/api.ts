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

export type Artist = {
  spotifyId: string
  name: string
  imageUrl: string | null
  spotifyUrl: string
}

export type Subscription = Artist & { subscribedAt: string }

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
      return (response.status === 204 ? undefined : await response.json()) as T
    },
    [getAccessTokenSilently],
  )
}
