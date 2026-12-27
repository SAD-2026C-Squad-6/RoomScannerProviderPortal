import { useState } from 'react'
import { NavLink, useLocation } from 'react-router-dom'

import { profileNavigation, type NavItem } from '@/config/navigation'
import { paths } from '@/config/routes'
import { Drawer } from '@/headless'
import { Button, MoreIcon, StatusLine } from '@/ui'

import { NavIconFor } from './navIcons'
import { shellStyles } from './shell.styles'
import type { NavCounts } from './types'

interface BottomNavProps {
  items: readonly NavItem[]
  counts: NavCounts
  onSignOut: () => void
  signingOut: boolean
  signOutError: string | null
}

/**
 * Phones: the four most used pages in a bottom bar within thumb reach, and the rest under More
 * (a drawer), so every page stays two taps away.
 */
export function BottomNav({ items, counts, onSignOut, signingOut, signOutError }: BottomNavProps) {
  const [moreOpen, setMoreOpen] = useState(false)
  const { pathname } = useLocation()
  const primary = items.filter((item) => item.primaryOnMobile)
  const rest = [...items.filter((item) => !item.primaryOnMobile), profileNavigation]
  const moreActive = rest.some((item) => pathname.startsWith(item.to))

  return (
    <>
      <nav aria-label="Main" className={shellStyles.bottom}>
        <ul className={shellStyles.bottomList}>
          {primary.map((item) => {
            const count = item.badge ? counts[item.badge] : undefined
            return (
              <li key={item.key}>
                <NavLink to={item.to} end={item.to === paths.today} className={shellStyles.bottomLink}>
                  <NavIconFor icon={item.icon} />
                  {item.label}
                  {count ? (
                    <span className={shellStyles.bottomBadge}>
                      {count}
                      <span className="sr-only"> waiting</span>
                    </span>
                  ) : null}
                </NavLink>
              </li>
            )
          })}
          <li>
            <button
              type="button"
              className={shellStyles.bottomLink}
              aria-expanded={moreOpen}
              aria-current={moreActive ? 'page' : undefined}
              onClick={() => setMoreOpen(true)}
            >
              <MoreIcon size={20} />
              More
            </button>
          </li>
        </ul>
      </nav>
      <Drawer
        open={moreOpen}
        onClose={() => setMoreOpen(false)}
        title="More"
        footer={
          <div className="flex w-full flex-col gap-3">
            {signOutError && <StatusLine tone="error">{signOutError}</StatusLine>}
            <Button variant="secondary" size="lg" className="w-full" loading={signingOut} loadingText="Signing out…" onClick={onSignOut}>
              Sign out
            </Button>
          </div>
        }
      >
        <ul className={shellStyles.moreList}>
          {rest.map((item) => (
            <li key={item.key}>
              <NavLink to={item.to} className={shellStyles.moreLink} onClick={() => setMoreOpen(false)}>
                <NavIconFor icon={item.icon} />
                {item.label}
              </NavLink>
            </li>
          ))}
        </ul>
      </Drawer>
    </>
  )
}
