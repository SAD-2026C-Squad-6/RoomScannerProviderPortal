import { Fragment, type ReactNode } from 'react'

export interface HeadlessListProps<T> {
  rows: readonly T[]
  getKey: (row: T) => string
  /** Row template. `actions` is what `renderActions` returned for this row. */
  renderRow: (row: T, actions: ReactNode) => ReactNode
  /** Action template for one row (buttons, a ⋯ menu). */
  renderActions?: (row: T) => ReactNode
  loading?: boolean
  /** User copy for a failed load; the business hook maps it from the API error. */
  error?: string | null
  renderLoading: () => ReactNode
  renderEmpty: () => ReactNode
  renderError?: (error: string) => ReactNode
}

/**
 * Shows loading, error, empty or the rows, in that order of precedence. Renders no wrapper,
 * so the page chooses the markup (table body, list, cards).
 */
export function HeadlessList<T>({
  rows,
  getKey,
  renderRow,
  renderActions,
  loading,
  error,
  renderLoading,
  renderEmpty,
  renderError,
}: HeadlessListProps<T>) {
  if (loading) return <>{renderLoading()}</>
  if (error) return <>{renderError ? renderError(error) : <p role="alert">{error}</p>}</>
  if (rows.length === 0) return <>{renderEmpty()}</>
  return (
    <>
      {rows.map((row) => (
        <Fragment key={getKey(row)}>{renderRow(row, renderActions?.(row))}</Fragment>
      ))}
    </>
  )
}
