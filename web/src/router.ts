export type View = 'home' | 'settings' | 'admin' | 'privacy'

export const PATHS: Record<View, string> = { home: '/', settings: '/settings', admin: '/admin', privacy: '/privacy' }

const NAVIGATE = 'nmf:navigate'

/** The current page; old hash links (#settings, #admin) and unknown paths are rewritten in place. */
export function currentView(): View {
  const legacy = window.location.hash.slice(1)
  const path = legacy === 'settings' || legacy === 'admin' ? PATHS[legacy] : window.location.pathname
  const view = (Object.keys(PATHS) as View[]).find((v) => PATHS[v] === path) ?? 'home'
  if (window.location.pathname !== PATHS[view] || legacy) {
    window.history.replaceState(null, '', PATHS[view] + window.location.search)
  }
  return view
}

export function navigate(path: string, { replace = false } = {}) {
  if (replace) window.history.replaceState(null, '', path)
  else if (path !== window.location.pathname) window.history.pushState(null, '', path)
  window.scrollTo(0, 0)
  window.dispatchEvent(new Event(NAVIGATE))
}

/** Calls back on in-app navigation and the browser's back and forward buttons. */
export function onNavigate(callback: () => void): () => void {
  window.addEventListener(NAVIGATE, callback)
  window.addEventListener('popstate', callback)
  return () => {
    window.removeEventListener(NAVIGATE, callback)
    window.removeEventListener('popstate', callback)
  }
}
