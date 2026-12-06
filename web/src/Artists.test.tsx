import { act, fireEvent, render, screen } from '@testing-library/react'
import { afterEach, beforeEach, expect, test, vi } from 'vitest'
import Artists from './Artists'
import type { Artist } from './api'

const api = vi.hoisted(() => vi.fn())

vi.mock('./api', async (importOriginal) => {
  const actual = await importOriginal<typeof import('./api')>()
  return { ...actual, useApi: () => api }
})

vi.mock('./useApiGet', () => ({
  useApiGet: () => ({ data: [], error: null, reload: vi.fn(), setData: vi.fn() }),
}))

const tyga: Artist = {
  spotifyId: 'tyga',
  name: 'Tyga',
  imageUrl: null,
  spotifyUrl: 'https://open.spotify.com/artist/tyga',
}

beforeEach(() => {
  api.mockReset()
  vi.useFakeTimers()
})

afterEach(() => {
  vi.useRealTimers()
})

test('a search shows the artists Spotify returned', async () => {
  api.mockResolvedValue([tyga])
  render(<Artists />)

  fireEvent.change(screen.getByRole('combobox', { name: 'Search Spotify artists' }), {
    target: { value: 'tyg' },
  })
  expect(api).not.toHaveBeenCalled()

  await act(async () => {
    vi.advanceTimersByTime(300)
    await Promise.resolve()
  })

  expect(api).toHaveBeenCalledWith('/artists/search?q=tyg')
  expect(screen.getByRole('option', { name: 'Tyga' })).toBeInTheDocument()
})
