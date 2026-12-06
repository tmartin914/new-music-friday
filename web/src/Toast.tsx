import type { ReactNode } from 'react'
import { createPortal } from 'react-dom'

/** Rendered into the shared #toasts stack in index.html, so toasts from different components don't overlap. */
export default function Toast({ children }: { children: ReactNode }) {
  const host = document.getElementById('toasts')
  const toast = (
    <div className="toast" role="status">
      {children}
    </div>
  )
  return host ? createPortal(toast, host) : toast
}
