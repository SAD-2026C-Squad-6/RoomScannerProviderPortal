import { Link } from 'react-router-dom'

import { paths } from '@/config/routes'
import { AsyncContent } from '@/headless'
import { ArchivedRoomList, useArchivedRooms, useBranches } from '@/modules/rooms'
import { PageHeader } from '@/ui'

/** Rooms taken off sale, read-only (PP-ROOM-S04). */
export default function ArchivedRoomsPage() {
  const archived = useArchivedRooms()
  const branches = useBranches()
  return (
    <div className="flex flex-col gap-6">
      <PageHeader
        back={
          <Link to={paths.rooms} className="text-sm font-semibold">
            All rooms
          </Link>
        }
        title="Archived rooms"
        description="Guests can’t find or book these rooms. Their booking history stays."
      />
      {/* Each room shows its branch's name and the date there, so the list waits for the branches too. */}
      <AsyncContent status={branches.status} error={branches.error} onRetry={branches.refetch}>
        <AsyncContent status={archived.status} error={archived.error} onRetry={archived.refetch}>
          <ArchivedRoomList
            rooms={archived.items}
            branches={branches.data ?? []}
            hasMore={archived.hasMore}
            loadingMore={archived.loadingMore}
            loadMoreFailed={Boolean(archived.loadMoreError)}
            onLoadMore={archived.loadMore}
          />
        </AsyncContent>
      </AsyncContent>
    </div>
  )
}
