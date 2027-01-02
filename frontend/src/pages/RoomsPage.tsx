import { useRef, useState, type ReactNode } from 'react'
import { Link, useSearchParams } from 'react-router-dom'

import { branchCountryNames } from '@/config/reference'
import { paths } from '@/config/routes'
import { AsyncContent, useReturnFocus } from '@/headless'
import {
  AddBranchForm,
  AddRoomForm,
  BranchPicker,
  NewRoomNote,
  RoomList,
  useBranches,
  useCatalogueReference,
  useNewRoomTracker,
  useRooms,
  type ArchivedRoom,
  type Branch,
  type BranchFilter,
  type Room,
} from '@/modules/rooms'
import { Button, PageHeader } from '@/ui'

type OpenForm = 'branch' | 'room' | null

/** Branches and the rooms guests can book (PP-ROOM-S01–S06). The branch filter lives in the URL. */
export default function RoomsPage() {
  const [params, setParams] = useSearchParams()
  const branches = useBranches()
  const reference = useCatalogueReference()
  const tracker = useNewRoomTracker()
  const [open, setOpen] = useState<OpenForm>(null)
  const [branchNote, setBranchNote] = useState<ReactNode>(null)
  const note = useRef<HTMLParagraphElement>(null)
  const focus = useReturnFocus()

  const list = branches.data ?? []
  const requested = params.get('branch')
  const filter: BranchFilter = requested && list.some((branch) => branch.id === requested) ? requested : 'all'
  const current = list.find((branch) => branch.id === filter) ?? null
  const rooms = useRooms(filter)
  const firstBranch = branches.status === 'success' && list.length === 0
  const formOpen: OpenForm = firstBranch ? 'branch' : open

  const clearNotes = () => {
    setBranchNote(null)
    tracker.clear()
  }
  const setFilter = (value: BranchFilter) => {
    clearNotes()
    setParams(value === 'all' ? {} : { branch: value }, { replace: true })
  }
  const openForm = (form: OpenForm) => {
    focus.remember()
    clearNotes()
    setOpen(form)
  }
  const closeForm = () => {
    setOpen(null)
    focus.restore()
  }
  const onBranchAdded = (branch: Branch) => {
    setFilter(branch.id)
    setBranchNote(`${branch.name} is added. Now add the rooms guests can book there.`)
    setOpen('room')
  }
  const onRoomSaved = (room: Room, photos: File[]) => {
    setOpen(null)
    setBranchNote(null)
    void tracker.track(room, photos)
  }
  const onArchived = (room: ArchivedRoom) => {
    clearNotes()
    // The archived row leaves the list; the note about it takes focus.
    requestAnimationFrame(() => note.current?.focus())
    setBranchNote(
      <>
        {room.name} is archived. <Link to={paths.archivedRooms}>See archived rooms</Link>
      </>,
    )
  }

  return (
    <div className="flex flex-col gap-6">
      <PageHeader
        title="Rooms"
        description={current && `${current.address}, ${current.cityName}, ${branchCountryNames[current.country]}`}
        actions={
          list.length > 0 && (
            <>
              <BranchPicker branches={list} value={filter} onChange={setFilter} />
              <Button variant="secondary" onClick={() => openForm('branch')}>
                Add branch
              </Button>
              <Button onClick={() => openForm('room')}>Add room</Button>
              <Link to={paths.archivedRooms} className="text-sm font-semibold">
                Archived rooms
              </Link>
            </>
          )
        }
      />
      <p ref={note} tabIndex={-1} role="status" className="m-0 text-sm font-semibold text-sage-800 outline-none empty:hidden focus-visible:outline-2 focus-visible:outline-solid focus-visible:outline-offset-4 focus-visible:outline-ink">
        {branchNote}
        {tracker.rooms.map((progress) => (
          <NewRoomNote key={progress.room.id} progress={progress} branches={list} />
        ))}
      </p>
      <AsyncContent status={branches.status} error={branches.error} onRetry={branches.refetch}>
        {formOpen && (
          <AsyncContent status={reference.status} error={reference.error} onRetry={reference.refetch}>
            {reference.data &&
              (formOpen === 'branch' ? (
                <AddBranchForm branches={list} cities={reference.data.cities} onAdded={onBranchAdded} onClose={firstBranch ? undefined : closeForm} />
              ) : (
                <AddRoomForm
                  key={filter}
                  branches={list}
                  branchId={current?.id ?? list[0]?.id ?? null}
                  reference={reference.data}
                  onSaved={onRoomSaved}
                  onClose={closeForm}
                />
              ))}
          </AsyncContent>
        )}
        {list.length > 0 && (
          <AsyncContent status={rooms.status} error={rooms.error} onRetry={rooms.refetch}>
            <RoomList
              rooms={rooms.items}
              branches={list}
              branch={current}
              hasMore={rooms.hasMore}
              loadingMore={rooms.loadingMore}
              loadMoreFailed={Boolean(rooms.loadMoreError)}
              onLoadMore={rooms.loadMore}
              newRoomId={tracker.rooms.at(-1)?.room.id}
              onArchived={onArchived}
            />
          </AsyncContent>
        )}
      </AsyncContent>
    </div>
  )
}
