import { useCallback, useEffect, useRef, useState } from 'react'
import { useApi, type Artist, type Subscription } from './api'
import { SearchIcon } from './icons'

const SEARCH_DEBOUNCE_MS = 300
const UNDO_TIMEOUT_MS = 5000

export default function Artists() {
  const api = useApi()
  const [subscriptions, setSubscriptions] = useState<Subscription[] | null>(null)
  const [query, setQuery] = useState('')
  const [results, setResults] = useState<Artist[]>([])
  const [searchOpen, setSearchOpen] = useState(false)
  const [lastAddedId, setLastAddedId] = useState<string | null>(null)
  const [removed, setRemoved] = useState<Artist | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const containerRef = useRef<HTMLDivElement>(null)
  const listRef = useRef<HTMLUListElement>(null)

  const loadSubscriptions = useCallback(
    () =>
      api<Subscription[]>('/me/subscriptions')
        .then(setSubscriptions)
        .catch((e: Error) => setError(e.message)),
    [api],
  )

  useEffect(() => {
    loadSubscriptions()
  }, [loadSubscriptions])

  useEffect(() => {
    const q = query.trim()
    if (!q) return
    let cancelled = false
    const timer = setTimeout(() => {
      api<Artist[]>(`/artists/search?q=${encodeURIComponent(q)}`)
        .then((found) => {
          if (cancelled) return
          setResults(found)
          setError(null)
        })
        .catch((e: Error) => !cancelled && setError(e.message))
    }, SEARCH_DEBOUNCE_MS)
    return () => {
      cancelled = true
      clearTimeout(timer)
    }
  }, [api, query])

  useEffect(() => {
    const close = (event: MouseEvent) => {
      if (!containerRef.current?.contains(event.target as Node)) setSearchOpen(false)
    }
    document.addEventListener('mousedown', close)
    return () => document.removeEventListener('mousedown', close)
  }, [])

  useEffect(() => {
    if (!lastAddedId) return
    listRef.current
      ?.querySelector(`[data-id="${lastAddedId}"]`)
      ?.scrollIntoView({ block: 'nearest', behavior: 'smooth' })
  }, [lastAddedId, subscriptions])

  useEffect(() => {
    if (!removed) return
    const timer = setTimeout(() => setRemoved(null), UNDO_TIMEOUT_MS)
    return () => clearTimeout(timer)
  }, [removed])

  const subscribedIds = new Set(subscriptions?.map((s) => s.spotifyId))
  const visibleResults = query.trim() ? results : []

  const subscribe = async (artist: Artist) => {
    setError(null)
    setNotice(null)
    try {
      const followed = await api<Subscription>(`/me/subscriptions/${artist.spotifyId}`, { method: 'PUT' })
      setNotice(followed.notice)
      setLastAddedId(artist.spotifyId)
      await loadSubscriptions()
    } catch (e) {
      setError((e as Error).message)
    }
  }

  const unsubscribe = async (artist: Artist) => {
    setError(null)
    try {
      await api(`/me/subscriptions/${artist.spotifyId}`, { method: 'DELETE' })
      setRemoved(artist)
      await loadSubscriptions()
    } catch (e) {
      setError((e as Error).message)
    }
  }

  const undoRemove = () => {
    if (!removed) return
    setRemoved(null)
    subscribe(removed)
  }

  return (
    <div className="card" ref={containerRef}>
      <div className="search">
        <SearchIcon />
        <input
          type="search"
          placeholder="Search and save your artists"
          aria-label="Search Spotify artists"
          value={query}
          onChange={(e) => {
            setQuery(e.target.value)
            setSearchOpen(true)
          }}
          onFocus={() => setSearchOpen(true)}
          onKeyDown={(e) => e.key === 'Escape' && setSearchOpen(false)}
        />
      </div>

      <div className="search-area">
        {searchOpen && visibleResults.length > 0 && (
          <ul className="results" role="listbox">
            {visibleResults.map((artist) => {
              const subscribed = subscribedIds.has(artist.spotifyId)
              return (
                <li
                  key={artist.spotifyId}
                  role="option"
                  aria-selected={subscribed}
                  title={subscribed ? `Remove ${artist.name}` : undefined}
                  onClick={() => {
                    if (subscribed) {
                      unsubscribe(artist)
                      return
                    }
                    setQuery('')
                    setResults([])
                    setSearchOpen(false)
                    subscribe(artist)
                  }}
                >
                  <ArtistImage artist={artist} />
                  <span className="artist-name">{artist.name}</span>
                  {subscribed && <span className="check">✓</span>}
                </li>
              )
            })}
          </ul>
        )}

        {error && <p className="error">{error}</p>}
        {notice && <p className="error">{notice}</p>}

        {subscriptions && subscriptions.length > 0 && (
          <>
            <h2>Followed Artists ({subscriptions.length})</h2>
            <ul className="saved" ref={listRef}>
              {subscriptions.map((artist) => (
                <li
                  key={artist.spotifyId}
                  data-id={artist.spotifyId}
                  className={artist.spotifyId === lastAddedId ? 'flash' : undefined}
                >
                  <a href={artist.spotifyUrl} target="_blank" rel="noreferrer">
                    <ArtistImage artist={artist} />
                  </a>
                  <span className="artist-name">{artist.name}</span>
                  <button className="danger" onClick={() => unsubscribe(artist)}>
                    Remove
                  </button>
                </li>
              ))}
            </ul>
          </>
        )}

        {subscriptions?.length === 0 && <p className="muted empty">Search above to follow your first artist.</p>}
      </div>

      {removed && (
        <div className="toast" role="status">
          Removed {removed.name}
          <button onClick={undoRemove}>Undo</button>
        </div>
      )}
    </div>
  )
}

function ArtistImage({ artist }: { artist: Artist }) {
  return artist.imageUrl ? (
    <img className="avatar" src={artist.imageUrl} alt="" />
  ) : (
    <span className="avatar placeholder" />
  )
}
