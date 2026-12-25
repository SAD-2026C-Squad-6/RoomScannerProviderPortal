import { useMemo } from 'react'
import { useSearchParams } from 'react-router-dom'

import { AsyncContent } from '@/headless'
import { useAuthSession } from '@/modules/auth'
import { StayLedger, useBookingCounts, useBookings, useBookingWorkflow, useStays, WaitingRequests } from '@/modules/bookings'
import { BranchPicker, useBranches, useRooms, type BranchFilter } from '@/modules/rooms'
import { PageHeader } from '@/ui'
import { addDays, formatLongDay, todayIso } from '@/utils/dates'

const LEDGER_NIGHTS = 14
const numberWords = ['No', 'One', 'Two', 'Three', 'Four', 'Five', 'Six', 'Seven', 'Eight', 'Nine']

function headline(waiting: number | undefined): string {
  if (waiting === undefined) return 'Today'
  const count = numberWords[waiting] ?? String(waiting)
  return waiting === 1 ? 'One guest is waiting on you.' : `${count} guests are waiting on you.`
}

/**
 * Design "Today": who is waiting for an answer, approved in place, and each room's next 14 nights.
 * The ledger's branch lives in the URL.
 */
export default function TodayPage() {
  const { user } = useAuthSession()
  const [params, setParams] = useSearchParams()
  const today = todayIso()
  const stayWindow = useMemo(() => ({ from: today, to: addDays(today, LEDGER_NIGHTS) }), [today])

  const branches = useBranches()
  const known = branches.data ?? []
  const requested = params.get('branch')
  const branch: BranchFilter = requested && known.some((entry) => entry.id === requested) ? requested : 'all'
  const branchId = branch === 'all' ? undefined : branch

  const counts = useBookingCounts()
  const waiting = useBookings({ view: 'waiting' })
  const workflow = useBookingWorkflow()
  const rooms = useRooms(branch)
  const stays = useStays(stayWindow, branchId)
  const ledgerRooms = rooms.items.filter((room) => room.status === 'on-sale').map((room) => ({ id: room.id, name: room.name, photoUrl: room.photos[0]?.thumbnailUrl }))

  return (
    <div className="flex flex-col gap-8">
      <div className="flex flex-wrap items-end gap-10">
        <PageHeader
          className="min-w-0 flex-[999_1_520px]"
          size="hero"
          eyebrow={`${formatLongDay()}${user?.companyName ? `, ${user.companyName}` : ''}`}
          title={headline(counts.data?.waiting)}
        />
        <div className="min-w-0 flex-[1_1_380px]">
          <WaitingRequests list={waiting} workflow={workflow} total={counts.data?.waiting} />
        </div>
      </div>
      <AsyncContent status={rooms.status === 'error' ? 'error' : stays.status} error={rooms.error ?? stays.error} onRetry={rooms.status === 'error' ? rooms.refetch : stays.refetch}>
        <StayLedger
          rooms={ledgerRooms}
          stays={stays.data ?? []}
          from={today}
          days={LEDGER_NIGHTS}
          controls={known.length > 1 && <BranchPicker branches={known} value={branch} onChange={(next) => setParams(next === 'all' ? {} : { branch: next })} />}
        />
      </AsyncContent>
    </div>
  )
}
