import { useEffect, useRef, useState, type KeyboardEvent } from 'react'
import { useAuth0 } from '@auth0/auth0-react'
import { useApi, type Me } from './api'
import Link from './Link'
import { PATHS, type View } from './router'
import { UserCircleIcon } from './icons'

type TestEmailResult = { sentTo: string; subject: string; releaseCount: number }

const MENU_ID = 'profile-menu'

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

  const buttonRef = useRef<HTMLButtonElement>(null)

  useEffect(() => {
    const close = (event: MouseEvent) => {
      if (!menuRef.current?.contains(event.target as Node)) setOpen(false)
    }
    document.addEventListener('mousedown', close)
    return () => document.removeEventListener('mousedown', close)
  }, [])

  useEffect(() => {
    if (open) menuItems(menuRef.current)[0]?.focus()
  }, [open])

  const onMenuKey = (event: KeyboardEvent<HTMLDivElement>) => {
    const items = menuItems(menuRef.current)
    const current = items.indexOf(document.activeElement as HTMLElement)
    if (event.key === 'Escape') {
      setOpen(false)
      buttonRef.current?.focus()
    } else if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
      event.preventDefault()
      const step = event.key === 'ArrowDown' ? 1 : -1
      items[(current + step + items.length) % items.length]?.focus()
    }
  }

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
      <button
        ref={buttonRef}
        className="icon-button"
        aria-label="Profile menu"
        aria-haspopup="menu"
        aria-expanded={open}
        aria-controls={MENU_ID}
        onClick={() => setOpen(!open)}
      >
        <UserCircleIcon />
      </button>
      {open && (
        <div className="menu" role="menu" id={MENU_ID} onKeyDown={onMenuKey}>
          {me && (
            <div className="menu-identity">
              <div>{me.name ?? me.email}</div>
              <small>
                {me.email}
                {isAdmin && ' · Admin'}
              </small>
            </div>
          )}
          {view !== 'home' && <MenuLink href={PATHS.home} label="My Artists" onClick={() => setOpen(false)} />}
          {view !== 'settings' && <MenuLink href={PATHS.settings} label="Settings" onClick={() => setOpen(false)} />}
          {isAdmin && view !== 'admin' && <MenuLink href={PATHS.admin} label="Admin" onClick={() => setOpen(false)} />}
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

function menuItems(menu: HTMLElement | null): HTMLElement[] {
  return Array.from(menu?.querySelectorAll<HTMLElement>('[role="menuitem"]:not(:disabled)') ?? [])
}

function MenuLink({ href, label, onClick }: { href: string; label: string; onClick: () => void }) {
  return (
    <Link role="menuitem" href={href} onClick={onClick}>
      {label}
    </Link>
  )
}
