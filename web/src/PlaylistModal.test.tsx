import { act, fireEvent, render, screen } from '@testing-library/react'
import { afterEach, expect, test, vi } from 'vitest'
import PlaylistModal from './PlaylistModal'

afterEach(() => {
  vi.useRealTimers()
})

test('a finished update can be closed, and Tab stays inside the dialog', async () => {
  vi.useFakeTimers()
  const onClose = vi.fn()
  render(
    <PlaylistModal
      creating={false}
      outcome={{ ok: true, trackCount: 2, playlistUrl: 'https://open.spotify.com/playlist/pl' }}
      onClose={onClose}
    />,
  )

  for (let step = 0; step < 4; step++) {
    await act(async () => {
      vi.advanceTimersByTime(300)
    })
  }

  expect(screen.getByRole('heading', { name: 'Playlist Updated' })).toBeInTheDocument()
  const open = screen.getByRole('link', { name: 'Open in Spotify' })
  const close = screen.getByRole('button', { name: 'Close' })
  close.focus()
  fireEvent.keyDown(document, { key: 'Tab' })
  expect(document.activeElement).toBe(open)
  fireEvent.keyDown(document, { key: 'Tab', shiftKey: true })
  expect(document.activeElement).toBe(close)

  fireEvent.keyDown(document, { key: 'Escape' })
  expect(onClose).toHaveBeenCalledOnce()
})
