import { isRouteErrorResponse, useRouteError } from 'react-router-dom'

import { ErrorPage } from '@/headless'

import { NotFoundPage } from './NotFoundPage'

/** A lazy page that failed to download (offline, or a new release replaced the file). */
function isChunkLoadError(error: unknown) {
  return error instanceof Error && /dynamically imported module|Importing a module script failed|Failed to fetch/i.test(error.message)
}

/** Shown in place of a page that crashed, so the rest of the app keeps working. */
export function RouteErrorPage() {
  const error = useRouteError()
  if (isRouteErrorResponse(error) && error.status === 404) return <NotFoundPage />
  const reload = () => window.location.reload()
  if (isChunkLoadError(error))
    return (
      <ErrorPage
        error={{ title: 'This page didn’t load', message: 'Check your connection, then reload the page.', retryable: true }}
        onRetry={reload}
      />
    )
  return (
    <ErrorPage
      error={{ title: 'Something went wrong on this page', message: 'Reload the page. If it keeps happening, sign out and back in.', retryable: true }}
      onRetry={reload}
    />
  )
}
