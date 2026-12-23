import { Link, useLocation, useNavigate, useParams, useSearchParams } from 'react-router-dom'

import { bookingViewLabels } from '@/config/reference'
import { paths } from '@/config/routes'
import { AsyncContent, Tabs } from '@/headless'
import {
  BookingDetailsPanel,
  BookingList,
  BookingOutcomeNote,
  BookingSearchField,
  bookingFiltersFromParams,
  bookingFiltersToParams,
  bookingViews,
  useBookingCounts,
  useBookingDetails,
  useBookings,
  useBookingWorkflow,
  type Booking,
  type BookingFilters,
} from '@/modules/bookings'
import { BranchPicker, useBranches } from '@/modules/rooms'
import { Button, cardStyles, EmptyState, PageHeader } from '@/ui'
import { cx } from '@/utils/cx'

const emptyText: Record<BookingFilters['view'], string> = {
  waiting: 'Nothing is waiting. New requests show up here.',
  upcoming: 'No upcoming stays.',
  past: 'No finished stays yet.',
  cancelled: 'No cancelled bookings.',
  archived: 'Nothing archived. Archive finished or cancelled bookings to tidy these lists.',
}

/**
 * The front desk (PP-MONEY-S01, PP-ROOM-M02): workflow lists with counts, newest waiting request
 * first, and one booking in full beside them. Filters live in the URL; the open booking in the path.
 */
export default function BookingsPage() {
  const { bookingRef } = useParams()
  const location = useLocation()
  const navigate = useNavigate()
  const [params, setParams] = useSearchParams()
  const filters = bookingFiltersFromParams(params)
  const branches = useBranches()
  const counts = useBookingCounts(filters.branchId)
  const list = useBookings(filters)
  const details = useBookingDetails(bookingRef)
  const workflow = useBookingWorkflow()

  const query = params.toString() ? `?${params.toString()}` : ''
  const hrefFor = (booking: Pick<Booking, 'ref'>) => `${paths.booking(booking.ref)}${query}`
  const update = (next: Partial<BookingFilters>) => setParams(bookingFiltersToParams({ ...filters, ...next }))
  const filtered = Boolean(filters.branchId || filters.term)
  const startDeclining = (location.state as { decline?: boolean } | null)?.decline === true

  const rowActions = (booking: Booking) => {
    if (booking.status !== 'waiting') return null
    const busy = workflow.pending[booking.ref]
    return (
      <>
        <Button size="sm" aria-label={`Approve ${booking.guestName}`} loading={busy === 'approve'} loadingText="Approving…" disabled={Boolean(busy)} onClick={() => void workflow.approve(booking.ref)}>
          Approve
        </Button>
        <Button size="sm" variant="secondary" aria-label={`Decline ${booking.guestName}`} disabled={Boolean(busy)} onClick={() => navigate(hrefFor(booking), { state: { decline: true } })}>
          Decline
        </Button>
      </>
    )
  }

  const rowProblem = workflow.problem && !bookingRef ? workflow.problem : null

  return (
    <div className="flex flex-col gap-6">
      <PageHeader
        title="Bookings"
        actions={
          <>
            {branches.data && branches.data.length > 1 && (
              <BranchPicker branches={branches.data} value={filters.branchId ?? 'all'} onChange={(branch) => update({ branchId: branch === 'all' ? undefined : branch })} />
            )}
            <BookingSearchField key={filters.term ?? ''} term={filters.term ?? ''} onSearch={(term) => update({ term: term || undefined })} />
          </>
        }
      />
      <BookingOutcomeNote workflow={workflow} />
      {rowProblem && (
        <p role="alert" className="m-0 text-sm font-semibold text-danger">
          {rowProblem.message}
        </p>
      )}

      <div className="flex flex-wrap items-start gap-7">
        <section aria-label="Booking lists" className={cx('min-w-0 flex-[999_1_560px] flex-col gap-4', bookingRef ? 'hidden lg:flex' : 'flex')}>
          <Tabs
            label="Show"
            tabs={bookingViews.map((view) => ({ key: view, label: bookingViewLabels[view], count: counts.data?.[view] }))}
            selectedKey={filters.view}
            onChange={(view) => update({ view })}
            panelClassName="mt-4"
          >
            <div className={cx(cardStyles.base, cardStyles.variants.raised, 'overflow-hidden')}>
              <BookingList
                list={list}
                label={`${bookingViewLabels[filters.view]} bookings`}
                renderActions={rowActions}
                hrefFor={hrefFor}
                selectedRef={bookingRef}
                empty={
                  filtered ? (
                    <EmptyState
                      title="No bookings match this search and filter."
                      action={
                        <Button variant="secondary" onClick={() => setParams(bookingFiltersToParams({ view: filters.view }))}>
                          Show all bookings
                        </Button>
                      }
                    />
                  ) : (
                    <EmptyState title={emptyText[filters.view]} />
                  )
                }
              />
            </div>
          </Tabs>
        </section>

        {bookingRef ? (
          <div className="flex min-w-0 flex-[1_1_340px] flex-col gap-3">
            <Link to={`${paths.bookings}${query}`} className="text-sm font-semibold lg:hidden">
              ← All bookings
            </Link>
            <AsyncContent status={details.status} error={details.error} onRetry={details.refetch}>
              {details.data && <BookingDetailsPanel key={`${details.data.ref}:${location.key}`} booking={details.data} workflow={workflow} startDeclining={startDeclining} />}
            </AsyncContent>
          </div>
        ) : (
          <p className="m-0 hidden flex-[1_1_340px] rounded-card border-[1.5px] border-dashed border-ink p-6 text-sm text-ink-3 lg:block">
            Pick a booking to see it in full: the price, the guest’s payment and your answer.
          </p>
        )}
      </div>
    </div>
  )
}
