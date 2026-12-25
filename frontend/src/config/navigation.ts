import { paths } from './routes'

export type NavIcon = 'home' | 'calendar' | 'bed' | 'tag' | 'star' | 'search' | 'user'

export interface NavItem {
  key: string
  label: string
  to: string
  icon: NavIcon
  /** Count shown beside the label, filled in by the shell (e.g. requests waiting for a reply). */
  badge?: 'pendingBookings'
  /** On phones only the first items fit the bottom bar; the rest go under "More". */
  primaryOnMobile?: boolean
}

/**
 * Main navigation, in the design's order (Today, Bookings, Rooms, Discounts, Ratings). Search is
 * added for PP-SEARCH-S01–S03, which the design leaves out (context §13).
 */
export const mainNavigation: readonly NavItem[] = [
  { key: 'today', label: 'Today', to: paths.today, icon: 'home', primaryOnMobile: true },
  { key: 'bookings', label: 'Bookings', to: paths.bookings, icon: 'calendar', badge: 'pendingBookings', primaryOnMobile: true },
  { key: 'rooms', label: 'Rooms', to: paths.rooms, icon: 'bed', primaryOnMobile: true },
  { key: 'discounts', label: 'Discounts', to: paths.discounts, icon: 'tag' },
  { key: 'ratings', label: 'Ratings', to: paths.ratings, icon: 'star' },
  { key: 'search', label: 'Search', to: paths.search, icon: 'search', primaryOnMobile: true },
]

export const profileNavigation: NavItem = { key: 'profile', label: 'Your business', to: paths.profile, icon: 'user' }
