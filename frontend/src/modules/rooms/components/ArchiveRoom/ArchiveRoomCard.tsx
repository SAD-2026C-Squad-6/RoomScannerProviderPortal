import { useRef } from 'react'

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
  const trigger = useRef<HTMLButtonElement>(null)
  return (
    <Card as="section" variant="flat" padding="lg" aria-labelledby="archive-room-title" className="flex flex-col gap-3">
      <h2 id="archive-room-title" className="m-0 text-sm font-semibold">
        Take this room off sale
      </h2>
      <p className="m-0 text-sm text-ink-2">Archived rooms disappear from search. Their booking history stays.</p>
      {/* Stays while the prompt shows, so "Keep it" can hand focus back to it. */}
      {archive.state !== 'archiving' && (
        <Button ref={trigger} variant="secondary" className="self-start" aria-expanded={archive.state !== 'idle'} onClick={archive.ask}>
          Archive room
        </Button>
      )}
      <ArchivePrompt
        roomName={room.name}
        state={archive.state}
        onArchive={() => void archive.archive()}
        onKeep={() => {
          archive.cancel()
          trigger.current?.focus()
        }}
      />
    </Card>
  )
}
