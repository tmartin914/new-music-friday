import { act, render, screen } from '@testing-library/react'
import { afterEach, beforeEach, expect, test, vi } from 'vitest'
import App from './App'
import type { Me } from './api'

const api = vi.hoisted(() => vi.fn())

vi.mock('@auth0/auth0-react', () => ({
  useAuth0: () => ({
    isLoading: false,
    isAuthenticated: true,
    error: undefined,
    loginWithRedirect: vi.fn(),
    logout: vi.fn(),
  }),
}))

vi.mock('./api', async (importOriginal) => {
  const actual = await importOriginal<typeof import('./api')>()
  return { ...actual, useApi: () => api }
})

const me: Me = {
  id: 1,
  email: 'tyler@test.invalid',
  name: 'Tyler',
  zip: '10001',
  radiusMiles: 25,
  unsubscribed: false,
  roles: [],
}

beforeEach(() => {
  api.mockReset()
  vi.useFakeTimers()
})

afterEach(() => {
  vi.useRealTimers()
})

test('a sleeping server shows a waking message and then loads', async () => {
  let asleep = true
  api.mockImplementation((path: string) => {
    if (asleep && (path === '/me' || path === '/me/flags')) return Promise.reject(new TypeError('Failed to fetch'))
    if (path === '/me') return Promise.resolve(me)
    if (path === '/me/flags') return Promise.resolve({})
    if (path === '/me/subscriptions') return Promise.resolve([])
    return Promise.resolve(null)
  })

  render(<App />)
  await act(async () => {
    await Promise.resolve()
    vi.advanceTimersByTime(3_000)
  })
  expect(screen.getByRole('status')).toHaveTextContent('Waking up the server')

  asleep = false
  await act(async () => {
    vi.advanceTimersByTime(5_000)
    await Promise.resolve()
  })
  expect(screen.queryByText(/Waking up the server/)).not.toBeInTheDocument()
  expect(screen.getByText('Search above to follow your first artist.')).toBeInTheDocument()
})
