import type { ReactNode } from 'react'
import { Link } from 'react-router-dom'

import { mainNavigation, profileNavigation } from '@/config/navigation'
import { paths } from '@/config/routes'
import { Avatar, Logo } from '@/ui'

import { BottomNav } from './BottomNav'
import { MainNav } from './MainNav'
import { OfflineBanner } from './OfflineBanner'
import { shellStyles } from './shell.styles'
import type { NavCounts } from './types'

export interface AppShellProps {
  businessName: string
  logoUrl?: string | null
  counts?: NavCounts
  onSignOut: () => void
  signingOut?: boolean
  signOutError?: string | null
  children: ReactNode
}

/**
 * The signed-in layout from the design: logo, pill navigation and the business account link on
 * top; a bottom bar on phones. Content goes in <main id="main">, reachable by the skip link.
 */
export function AppShell({ businessName, logoUrl, counts = {}, onSignOut, signingOut = false, signOutError = null, children }: AppShellProps) {
  return (
    <div className={shellStyles.page}>
      <a href="#main" className={shellStyles.skip}>
        Skip to content
      </a>
      <div className={shellStyles.inner}>
        <header className={shellStyles.header}>
          <Link to={paths.today} className={shellStyles.homeLink} aria-label="RoomScanner, Today">
            <Logo />
          </Link>
          <MainNav items={mainNavigation} counts={counts} />
          <Link to={profileNavigation.to} className={shellStyles.account} aria-label={`${businessName}, ${profileNavigation.label}`}>
            <span className={shellStyles.accountName}>{businessName}</span>
            <Avatar name={businessName} imageUrl={logoUrl} size={36} />
          </Link>
        </header>
        <OfflineBanner />
        <main id="main" tabIndex={-1} className={shellStyles.main}>
          {children}
        </main>
      </div>
      <BottomNav items={mainNavigation} counts={counts} onSignOut={onSignOut} signingOut={signingOut} signOutError={signOutError} />
    </div>
  )
}
