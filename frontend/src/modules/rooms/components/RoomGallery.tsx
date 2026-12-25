import { IMAGE_MAX_BYTES, IMAGE_TYPES } from '@/config/limits'
import { ImageUploader } from '@/headless/ImageUploader'

import { useRoomImages, type Room } from '../hooks'
import { StaleNotice } from './RoomSection'
import { button, notice } from './rooms.styles'

interface RoomGalleryProps {
  room: Room
  onChange: (change: Partial<Room>) => void
  /** Reload the room after a version conflict. */
  onReload: () => void
}

const readOnlyReason: Record<string, string> = {
  DRAFT: 'Photos can be added once the room is published.',
  ARCHIVE_PENDING: 'This room is being archived, so its photos can no longer change.',
}

/**
 * Room photos (PP-ROOM-S05): upload, remove, reorder, make cover. The first photo is the cover
 * in search results. Each refused file gets its own line, so the ones that went in stay put.
 */
export function RoomGallery({ room, onChange, onReload }: RoomGalleryProps) {
  const gallery = useRoomImages(room, onChange)

  return (
    <div className="flex flex-col gap-3">
      <ImageUploader
        label="Photos"
        headingLevel={2}
        images={gallery.images}
        maxImages={gallery.maxImages}
        maxBytes={IMAGE_MAX_BYTES}
        acceptedTypes={IMAGE_TYPES}
        onUpload={(files) => void gallery.upload(files)}
        onRemove={(id) => void gallery.remove(id)}
        onReorder={(ids) => void gallery.reorder(ids)}
        disabled={!gallery.canEdit}
        disabledReason={readOnlyReason[room.status]}
        pending={gallery.uploadQueue}
        busyIds={gallery.busyIds}
      />

      {gallery.isConflict ? (
        <StaleNotice onReload={onReload} />
      ) : (
        gallery.errors.length > 0 && (
          <div className="flex flex-col items-start gap-1.5">
            {gallery.errors.map((message, index) => (
              <span key={index} role="alert" className={notice.line}>
                {message}
              </span>
            ))}
            <button type="button" className={button.small} onClick={gallery.clearErrors}>
              Dismiss
            </button>
          </div>
        )
      )}
    </div>
  )
}
