import { useNavigate, useParams, useSearchParams } from 'react-router-dom'

import { RoomManager } from '@/modules/rooms'

const withBranch = (path: string, branch: string | null) => (branch ? `${path}?${new URLSearchParams({ branch })}` : path)

/**
 * /rooms (the list) and /rooms/:roomId (one room). The open room and the branch filter live in
 * the URL, so a view survives a reload and can be bookmarked or shared; Back returns to the list.
 */
export default function RoomsPage() {
  const { roomId = null } = useParams<{ roomId: string }>()
  const [searchParams] = useSearchParams()
  const navigate = useNavigate()
  const branchId = searchParams.get('branch')

  const roomHref = (id: string) => withBranch(`/rooms/${encodeURIComponent(id)}`, branchId)
  const listHref = withBranch('/rooms', branchId)

  return (
    <main className="mx-auto w-full max-w-page px-gutter pt-5 pb-14 sm:pt-8">
      <RoomManager
        branchId={branchId}
        onBranchChange={(branch) => navigate(withBranch('/rooms', branch))}
        selectedRoomId={roomId}
        onSelectRoom={(id) => {
          navigate(id ? roomHref(id) : listHref)
          window.scrollTo?.({ top: 0 })
        }}
        roomHref={roomHref}
        listHref={listHref}
      />
    </main>
  )
}
