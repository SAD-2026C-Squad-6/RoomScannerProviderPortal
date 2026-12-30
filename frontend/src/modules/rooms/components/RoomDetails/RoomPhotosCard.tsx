import { imageLimits } from '@/config/limits'
import { ImageUploader } from '@/headless'
import { Card } from '@/ui'

import { useRoomPhotos } from '../../hooks'
import type { Room, RoomPhoto, RoomStatus } from '../../types'

export interface RoomPhotosCardProps {
  room: Room
  onChanged: (photos: RoomPhoto[], version: number) => void
  onConflict: () => void
}

const hint: Record<RoomStatus, string> = {
  'on-sale': 'The first photo is the cover guests see.',
  'setting-up': 'Photos can be changed once the room is on sale.',
  refused: 'This room isn’t on sale, so its photos can’t be changed.',
  archiving: 'This room is being archived, so its photos can’t be changed.',
}

/** The room's photos: add several at once, remove, reorder, pick the cover (PP-ROOM-S05). */
export function RoomPhotosCard({ room, onChanged, onConflict }: RoomPhotosCardProps) {
  const photos = useRoomPhotos({ room, onChanged, onConflict })
  return (
    <Card as="section" variant="raised" padding="lg" aria-labelledby="room-photos-title" className="flex flex-col gap-3">
      <h2 id="room-photos-title" className="m-0 font-display text-xl font-bold tracking-title">
        Photos
      </h2>
      {/* The uploader states the file rules and the count; only what it can't know goes here. */}
      <p className="m-0 text-meta text-ink-3">{hint[room.status]}</p>
      <ImageUploader
        images={photos.images}
        limits={imageLimits}
        onAdd={(files) => void photos.add(files)}
        onRemove={(image) => void photos.remove(image)}
        onMove={(image, toIndex) => void photos.move(image, toIndex)}
        editable={room.status === 'on-sale'}
        busy={photos.busy}
        note={photos.note}
        errors={photos.errors}
        subject={room.name}
      />
    </Card>
  )
}
