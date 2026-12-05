import { useEffect, useRef, useState } from 'react'
import { useAuth0 } from '@auth0/auth0-react'
import type { Me } from './api'
import { UserCircleIcon } from './icons'

export default function ProfileMenu({ me }: { me: Me | null }) {
  const { logout } = useAuth0()
  const [open, setOpen] = useState(false)
  const menuRef = useRef<HTMLDivElement>(null)

  useEffect(() => {
    const close = (event: MouseEvent) => {
      if (!menuRef.current?.contains(event.target as Node)) setOpen(false)
    }
    document.addEventListener('mousedown', close)
    return () => document.removeEventListener('mousedown', close)
  }, [])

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
                {me.roles.includes('ADMIN') && ' · admin'}
              </small>
            </div>
          )}
          <button role="menuitem" onClick={() => logout({ logoutParams: { returnTo: window.location.origin } })}>
            Sign out
          </button>
        </div>
      )}
    </div>
  )
}
