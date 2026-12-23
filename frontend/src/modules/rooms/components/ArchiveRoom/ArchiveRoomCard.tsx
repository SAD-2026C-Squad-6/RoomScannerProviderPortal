import { Button, Card } from '@/ui'

import { useArchiveRoom } from '../../hooks'
import type { ArchivedRoom, Room } from '../../types'
import { ArchivePrompt } from './ArchivePrompt'

export interface ArchiveRoomCardProps {
  room: Room
  onArchived: (room: ArchivedRoom) => void
}

/** "Take this room off sale" on the room's page (PP-ROOM-S04). */
export function ArchiveRoomCard({ room, onArchived }: ArchiveRoomCardProps) {
  const archive = useArchiveRoom(room.id, { onArchived })
  return (
    <Card as="section" variant="flat" padding="lg" aria-labelledby="archive-room-title" className="flex flex-col gap-3">
      <h2 id="archive-room-title" className="m-0 text-sm font-semibold">
        Take this room off sale
      </h2>
      <p className="m-0 text-sm text-ink-2">Archived rooms disappear from search. Their booking history stays.</p>
      {archive.state === 'idle' && (
        <Button variant="secondary" className="self-start" onClick={archive.ask}>
          Archive room
        </Button>
      )}
      <ArchivePrompt roomName={room.name} state={archive.state} onArchive={() => void archive.archive()} onKeep={archive.cancel} />
    </Card>
  )
}
