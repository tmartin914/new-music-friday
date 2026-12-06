import { useEffect, useRef, useState } from 'react'
import { useAuth0 } from '@auth0/auth0-react'
import { useApi, type Me } from './api'
import type { View } from './App'
import { UserCircleIcon } from './icons'

type TestEmailResult = { sentTo: string; subject: string; releaseCount: number }

type Props = {
  me: Me | null
  view: View
  onNotice: (message: string) => void
}

export default function ProfileMenu({ me, view, onNotice }: Props) {
  const { logout } = useAuth0()
  const api = useApi()
  const [open, setOpen] = useState(false)
  const [sending, setSending] = useState(false)
  const menuRef = useRef<HTMLDivElement>(null)
  const isAdmin = me?.roles.includes('ADMIN') ?? false

  useEffect(() => {
    const close = (event: MouseEvent) => {
      if (!menuRef.current?.contains(event.target as Node)) setOpen(false)
    }
    document.addEventListener('mousedown', close)
    return () => document.removeEventListener('mousedown', close)
  }, [])

  const sendTestEmail = async () => {
    setOpen(false)
    setSending(true)
    onNotice('Sending a test email…')
    try {
      const result = await api<TestEmailResult>('/admin/jobs/weekly/test-email', { method: 'POST' })
      onNotice(`Sent "${result.subject}" to ${result.sentTo} (${result.releaseCount} releases)`)
    } catch (e) {
      onNotice(`Test email failed: ${(e as Error).message}`)
    } finally {
      setSending(false)
    }
  }

  return (
    <div className="profile" ref={menuRef}>
      <button className="icon-button" aria-label="Profile menu" aria-expanded={open} onClick={() => setOpen(!open)}>
        <UserCircleIcon />
      </button>
      {open && (
        <div className="menu" role="menu">
          {me && (
            <div className="menu-identity">
              <div>{me.name ?? me.email}</div>
              <small>
                {me.email}
                {isAdmin && ' · Admin'}
              </small>
            </div>
          )}
          {view !== 'home' && <MenuLink hash="" label="My Artists" onClick={() => setOpen(false)} />}
          {view !== 'settings' && <MenuLink hash="settings" label="Settings" onClick={() => setOpen(false)} />}
          {isAdmin && view !== 'admin' && <MenuLink hash="admin" label="Admin" onClick={() => setOpen(false)} />}
          {isAdmin && (
            <button role="menuitem" onClick={sendTestEmail} disabled={sending}>
              Send Me a Test Email
            </button>
          )}
          <button role="menuitem" onClick={() => logout({ logoutParams: { returnTo: window.location.origin } })}>
            Sign Out
          </button>
        </div>
      )}
    </div>
  )
}

function MenuLink({ hash, label, onClick }: { hash: string; label: string; onClick: () => void }) {
  return (
    <button
      role="menuitem"
      onClick={() => {
        onClick()
        window.location.hash = hash
      }}
    >
      {label}
    </button>
  )
}
