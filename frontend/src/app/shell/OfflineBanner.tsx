import { useSyncExternalStore } from 'react'

import { shellStyles } from './shell.styles'

function subscribe(onChange: () => void) {
  window.addEventListener('online', onChange)
  window.addEventListener('offline', onChange)
  return () => {
    window.removeEventListener('online', onChange)
    window.removeEventListener('offline', onChange)
  }
}

/** Says so when the device loses its connection, before a request fails (Nielsen 1). */
export function OfflineBanner() {
  const online = useSyncExternalStore(subscribe, () => navigator.onLine, () => true)
  if (online) return null
  return (
    <p role="status" className={shellStyles.offline}>
      <strong>You’re offline.</strong> Changes can’t be saved until the connection is back.
    </p>
  )
}
