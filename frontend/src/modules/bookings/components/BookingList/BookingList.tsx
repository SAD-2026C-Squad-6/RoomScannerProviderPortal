import type { ReactNode } from 'react'

import { HeadlessList, type ListItemContext } from '@/headless'
import { cx } from '@/utils/cx'

import type { Booking } from '../../types'
import { BookingCard, workflowColumns, type BookingCardVariant } from './BookingCard'

/** What a booking list hook gives (useBookings, useRoomBookings). */
export interface BookingListSource {
  items: readonly Booking[]
  status: 'loading' | 'success' | 'error'
  error: { title: string } | null
  hasMore: boolean
  loadingMore: boolean
  loadMoreError: { title: string } | null
  loadMore: () => void
  refetch: () => void
}

export interface BookingListProps {
  list: BookingListSource
  /** Accessible name, e.g. "Waiting bookings". */
  label: string
  variant?: BookingCardVariant
  /** Per-booking actions from the page (Approve, Decline). */
  renderActions?: (booking: Booking) => ReactNode
  /** Replace the default BookingCard template. */
  renderItem?: (booking: Booking, context: ListItemContext) => ReactNode
  /** Link each guest name to this booking's details. */
  hrefFor?: (booking: Booking) => string
  selectedRef?: string
  empty?: ReactNode
  /** Shown once every page is loaded. */
  endText?: ReactNode
  /** False: show only the items given, without "Show more" or loading on scroll. */
  paged?: boolean
}

/**
 * Headless BookingList (ARCH-D03, FE-U01): the list behaviour of HeadlessList (loading, empty,
 * error, more pages) with a booking row template and the page's actions. The Bookings page shows
 * full workflow rows with actions; a room's page shows compact, read-only history.
 */
export function BookingList({ list, label, variant = 'workflow', renderActions, renderItem, hrefFor, selectedRef, empty, endText, paged = true }: BookingListProps) {
  const workflow = variant === 'workflow'
  const rows = (
    <HeadlessList
      items={list.items}
      getKey={(booking) => booking.ref}
      status={list.status}
      label={label}
      className="m-0 list-none p-0"
      itemClassName="border-b border-dashed border-line last:border-b-0"
      renderItem={
        renderItem ??
        ((booking, { actions }) => (
          <BookingCard booking={booking} variant={variant} actions={actions || undefined} href={hrefFor?.(booking)} selected={booking.ref === selectedRef} />
        ))
      }
      renderActions={renderActions}
      empty={empty}
      error={list.error?.title}
      onRetry={list.refetch}
      pagination={
        paged
          ? {
              hasMore: list.hasMore,
              loadingMore: list.loadingMore,
              onLoadMore: list.loadMore,
              error: list.loadMoreError?.title,
              auto: true,
              label: 'Show more bookings',
              endText,
            }
          : undefined
      }
    />
  )
  if (!workflow) return rows
  return (
    <div className="overflow-x-auto">
      <div className="min-w-[640px]">
        <div aria-hidden="true" className={cx(workflowColumns, 'border-b-[1.5px] border-ink bg-sunken px-5 py-3 text-meta text-ink-3')}>
          <span>Guest</span>
          <span>Stay</span>
          <span className="text-right">Total</span>
          <span>Status</span>
        </div>
        {rows}
      </div>
    </div>
  )
}
