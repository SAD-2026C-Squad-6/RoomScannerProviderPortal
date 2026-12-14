import type { ReactNode } from 'react'

import { SessionProvider } from './session'

/**
 * Composes every global-state provider. Mounted once in main.tsx.
 * Add new slices here, each as its own context + reducer like session/.
 * Keep server data (rooms, bookings, ...) out of global state: it belongs to module hooks.
 */
export function AppStateProvider({ children }: { children: ReactNode }) {
  return <SessionProvider>{children}</SessionProvider>
}
