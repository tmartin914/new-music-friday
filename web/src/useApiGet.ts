import { useCallback, useEffect, useRef, useState } from 'react'
import { useApi } from './api'

export type ApiGet<T> = {
  /** null until the first load succeeds. */
  data: T | null
  /** The last load's error, cleared by the next successful one. */
  error: string | null
  reload: () => Promise<void>
  /** Replaces the data, e.g. with what a POST returned, and discards any load still in flight. */
  setData: (data: T) => void
}

/**
 * GETs `path` on mount and on every `reload()`. Only the latest request counts: a slow response that comes back after
 * a newer one (or after unmount) is dropped.
 */
export function useApiGet<T>(path: string): ApiGet<T> {
  const api = useApi()
  const [data, setState] = useState<T | null>(null)
  const [error, setError] = useState<string | null>(null)
  const latest = useRef(0)

  const reload = useCallback(() => {
    const request = ++latest.current
    return api<T>(path).then(
      (result) => {
        if (request !== latest.current) return
        setState(result)
        setError(null)
      },
      (e: Error) => {
        if (request === latest.current) setError(e.message)
      },
    )
  }, [api, path])

  useEffect(() => {
    const requests = latest
    reload()
    return () => {
      requests.current++
    }
  }, [reload])

  const setData = useCallback((value: T) => {
    latest.current++
    setState(value)
  }, [])

  return { data, error, reload, setData }
}
