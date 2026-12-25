import { NavLink } from 'react-router-dom'

import type { NavItem } from '@/config/navigation'
import { paths } from '@/config/routes'

import { shellStyles } from './shell.styles'
import type { NavCounts } from './types'

/** The design's pill navigation (tablet and desktop). NavLink sets aria-current on the active page. */
export function MainNav({ items, counts }: { items: readonly NavItem[]; counts: NavCounts }) {
  return (
    <nav aria-label="Main" className={shellStyles.nav}>
      {items.map((item) => {
        const count = item.badge ? counts[item.badge] : undefined
        return (
          <NavLink key={item.key} to={item.to} end={item.to === paths.today} className={shellStyles.navLink}>
            {item.label}
            {count ? (
              <span className={shellStyles.badge}>
                {count}
                <span className="sr-only"> waiting</span>
              </span>
            ) : null}
          </NavLink>
        )
      })}
    </nav>
  )
}
