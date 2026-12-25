import { imageLimits } from '@/config/limits'
import { ImageUploader } from '@/headless'
import { Card } from '@/ui'

import { useRoomPhotos } from '../../hooks'
import type { Room, RoomPhoto } from '../../types'

export interface RoomPhotosCardProps {
  room: Room
  onChanged: (photos: RoomPhoto[], version: number) => void
  onConflict: () => void
}

/** The room's photos: add several at once, remove, reorder, pick the cover (PP-ROOM-S05). */
export function RoomPhotosCard({ room, onChanged, onConflict }: RoomPhotosCardProps) {
  const photos = useRoomPhotos({ room, onChanged, onConflict })
  const onSale = room.status === 'on-sale'
  return (
    <Card as="section" variant="raised" padding="lg" aria-labelledby="room-photos-title" className="flex flex-col gap-3">
      <div className="flex flex-wrap items-baseline justify-between gap-2">
        <h2 id="room-photos-title" className="m-0 font-display text-xl font-bold tracking-title">
          Photos
        </h2>
        <span className="text-meta text-ink-3">
          {room.photos.length} of {imageLimits.maxCount}
        </span>
      </div>
      <p className="m-0 text-meta text-ink-3">
        {onSale ? 'JPEG or PNG, up to 5 MB each. The first photo is the cover.' : 'Photos can be changed once the room is on sale.'}
      </p>
      <ImageUploader
        images={photos.images}
        limits={imageLimits}
        onAdd={(files) => void photos.add(files)}
        onRemove={(image) => void photos.remove(image)}
        onMove={(image, toIndex) => void photos.move(image, toIndex)}
        editable={onSale}
        busy={photos.busy}
        note={photos.note}
        errors={photos.errors}
        subject={room.name}
      />
    </Card>
  )
}
