export type Me = {
  id: number
  email: string
  name: string | null
  zip: string | null
  radiusMiles: number
  unsubscribed: boolean
  roles: string[]
}

export async function apiGet<T>(path: string, accessToken: string): Promise<T> {
  const response = await fetch(`${import.meta.env.VITE_API_URL}${path}`, {
    headers: { Authorization: `Bearer ${accessToken}` },
  })
  if (!response.ok) {
    const problem = await response.json().catch(() => null)
    throw new Error(problem?.detail ?? `${response.status} ${response.statusText}`)
  }
  return response.json()
}
