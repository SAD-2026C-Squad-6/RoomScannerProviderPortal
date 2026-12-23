import { useEffect } from 'react'
import { Outlet, ScrollRestoration, useMatches } from 'react-router-dom'

import { SessionGate } from '@/modules/auth'

/** Route `handle` data: the page title shown in the browser tab. */
export interface RouteHandle {
  title?: string
}

function useDocumentTitle() {
  const matches = useMatches()
  const title = [...matches].reverse().find((match) => (match.handle as RouteHandle | undefined)?.title)?.handle as RouteHandle | undefined
  useEffect(() => {
    document.title = title?.title ? `${title.title} · RoomScanner` : 'RoomScanner for hosts'
  }, [title?.title])
}

export function RootLayout() {
  useDocumentTitle()
  return (
    <SessionGate>
      <Outlet />
      <ScrollRestoration />
    </SessionGate>
  )
}
