import { useId, useMemo } from 'react'

import { useBranches, useRooms, type Branch, type BranchesState } from '../hooks'
import { RoomDetailsPanel } from './RoomDetailsPanel'
import { RoomList } from './RoomList'
import { ErrorNotice } from './RoomSection'
import { text } from './rooms.styles'

export interface RoomManagerProps {
  /** Branch filter; null = all branches. Owned by the page (kept in the URL). */
  branchId: string | null
  onBranchChange: (branchId: string | null) => void
  /** The open room; null = the list. Owned by the page (kept in the URL). */
  selectedRoomId: string | null
  onSelectRoom: (roomId: string | null) => void
  /** URL of a room's page, so room names are real links (open in a new tab works). */
  roomHref: (roomId: string) => string
  /** URL of the list, for "All rooms". */
  listHref: string
}

interface BranchPickerProps {
  branchId: string | null
  branches: Branch[]
  loading: boolean
  disabled: boolean
  onChange: (branchId: string | null) => void
}

/** "Branch [All branches ▾]" as one pill (design: Rooms). A native select, so it works everywhere. */
function BranchPicker({ branchId, branches, loading, disabled, onChange }: BranchPickerProps) {
  const id = useId()
  return (
    <div className="relative flex h-11 items-center gap-2 rounded-full border-[1.5px] border-ink bg-surface pl-4 pr-3 text-sm focus-within:outline-2 focus-within:outline-offset-2 focus-within:outline-sage-600 hover:bg-hover">
      <label htmlFor={id} className="font-medium">
        Branch
      </label>
      <select
        id={id}
        className="min-w-0 max-w-[60vw] cursor-pointer appearance-none bg-transparent pr-5 font-semibold text-ink outline-none disabled:cursor-not-allowed sm:max-w-72"
        value={branchId ?? ''}
        onChange={(event) => onChange(event.target.value || null)}
        disabled={disabled}
      >
        <option value="">{loading ? 'Loading…' : 'All branches'}</option>
        {branches.map((branch) => (
          <option key={branch.id} value={branch.id}>
            {branch.name}, {branch.cityName}
          </option>
        ))}
      </select>
      <svg
        className="pointer-events-none absolute right-3.5 size-3.5"
        viewBox="0 0 24 24"
        fill="none"
        stroke="currentColor"
        strokeWidth="2.4"
        strokeLinecap="round"
        strokeLinejoin="round"
        aria-hidden="true"
      >
        <path d="M6 9l6 6 6-6" />
      </svg>
    </div>
  )
}

function RoomListView({ branchId, onBranchChange, onSelectRoom, roomHref, branchNames, branches }: RoomManagerProps & ListViewExtras) {
  const rooms = useRooms(branchId)

  const noBranches = branches.status === 'success' && branches.branches.length === 0
  const empty = noBranches
    ? 'No rooms yet. Add a branch first, then add rooms to it.'
    : branchId
      ? 'This branch has no rooms yet.'
      : 'No rooms yet. Add a room to a branch to start selling it.'

  return (
    <div className="flex flex-col gap-6 sm:gap-8">
      <div className="flex flex-wrap items-end justify-between gap-5">
        <h1 className={text.pageTitle}>Rooms</h1>
        <BranchPicker
          branchId={branchId}
          branches={branches.branches}
          loading={branches.status === 'loading'}
          disabled={branches.status !== 'success'}
          onChange={onBranchChange}
        />
      </div>
      {branches.error && <ErrorNotice message={branches.error} onRetry={branches.reload} />}

      <RoomList
        rooms={rooms.rooms}
        status={rooms.status}
        error={rooms.error}
        onRetry={rooms.reload}
        hasMore={rooms.hasMore}
        loadingMore={rooms.loadingMore}
        loadMoreError={rooms.loadMoreError}
        onLoadMore={rooms.loadMore}
        branchNames={branchNames}
        roomHref={roomHref}
        onSelectRoom={onSelectRoom}
        empty={empty}
      />
    </div>
  )
}

interface ListViewExtras {
  branchNames: Record<string, string>
  branches: BranchesState
}

/**
 * Rooms management (ROOM-S03, S05, S06, M01). Two views, as in the design: the provider's rooms
 * as a list filtered by branch, and one room's page with its photos, amenities and availability.
 */
export function RoomManager(props: RoomManagerProps) {
  const branches = useBranches()
  const branchNames = useMemo(() => Object.fromEntries(branches.branches.map((branch) => [branch.id, branch.name])), [branches.branches])

  if (props.selectedRoomId === null) return <RoomListView {...props} branches={branches} branchNames={branchNames} />

  return (
    <RoomDetailsPanel
      key={props.selectedRoomId}
      roomId={props.selectedRoomId}
      branchNames={branchNames}
      listHref={props.listHref}
      onBack={() => props.onSelectRoom(null)}
    />
  )
}
