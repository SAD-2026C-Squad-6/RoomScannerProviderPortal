import { useCallback, useState } from 'react'

import { imageLimits } from '@/config/limits'
import { checkImages, type UploaderImage } from '@/headless'

import { PhotoRejection, RoomConflict } from '../errors'
import { roomService } from '../services'
import type { Room, RoomPhoto } from '../types'

interface UseRoomPhotosOptions {
  room: Room
  /** The room's photos and version after each change. */
  onChanged: (photos: RoomPhoto[], version: number) => void
  /** The photos changed elsewhere: reload the room. */
  onConflict: () => void
}

function refusal(error: unknown, fileName: string): string {
  if (error instanceof PhotoRejection) {
    switch (error.reason) {
      case 'type':
        return `${fileName} can’t be read as a JPEG or PNG. The file may be damaged.`
      case 'size':
        return `${fileName} is over 5 MB.`
      case 'count':
        return `${fileName} wasn’t added. A room can have ${imageLimits.maxCount} photos.`
      case 'not-on-sale':
        return `${fileName} wasn’t added. Photos can be added once the room is on sale.`
    }
  }
  return `${fileName} wasn’t added. Try again.`
}

const left = (count: number) => imageLimits.maxCount - count

/**
 * Add, remove and reorder a room's photos on the server (PP-ROOM-S05). Uploads go one at a time,
 * each shown in place while it uploads; every change says what happened.
 */
export function useRoomPhotos({ room, onChanged, onConflict }: UseRoomPhotosOptions) {
  const [uploading, setUploading] = useState<UploaderImage[]>([])
  const [busy, setBusy] = useState(false)
  const [note, setNote] = useState<string | null>(null)
  const [errors, setErrors] = useState<string[]>([])

  // The cover is shown large, where the 400-pixel thumbnail would look blurry
  const images: UploaderImage[] = [
    ...room.photos.map((photo, index) => ({ id: photo.id, url: index === 0 ? photo.fullUrl : photo.thumbnailUrl, alt: `Photo ${index + 1} of ${room.name}` })),
    ...uploading,
  ]

  const add = useCallback(
    async (files: File[]) => {
      const { accepted, rejected } = checkImages(files, imageLimits, room.photos.length)
      const messages = rejected.map((rejection) => rejection.message)
      setErrors(messages)
      setNote(null)
      if (accepted.length === 0) return
      const pending = accepted.map((file, index) => ({ id: `upload-${Date.now()}-${index}`, url: URL.createObjectURL(file), alt: `Uploading ${file.name}`, status: 'uploading' as const }))
      setUploading(pending)
      setBusy(true)
      let added = 0
      let count = room.photos.length
      for (const [index, file] of accepted.entries()) {
        const placeholder = pending[index]!
        try {
          const result = await roomService.addPhoto(room.id, file)
          onChanged(result.photos, result.version)
          count = result.photos.length
          added += 1
        } catch (error) {
          messages.push(refusal(error, file.name))
          setErrors([...messages])
        }
        URL.revokeObjectURL(placeholder.url)
        setUploading((current) => current.filter((image) => image.id !== placeholder.id))
      }
      setBusy(false)
      if (added > 0) {
        const more = left(count) > 0 ? `You can add ${left(count)} more.` : 'That’s the most a room can have.'
        setNote(`${added === 1 ? '1 photo' : `${added} photos`} added. ${more}`)
      }
    },
    [room.id, room.photos.length, onChanged],
  )

  const remove = useCallback(
    async (image: UploaderImage) => {
      const index = room.photos.findIndex((photo) => photo.id === image.id)
      setBusy(true)
      setErrors([])
      try {
        const result = await roomService.removePhoto(room.id, image.id)
        onChanged(result.photos, result.version)
        const cover = index === 0 && result.photos.length > 0 ? ' The next photo is the cover now.' : ''
        setNote(`Photo removed. ${result.photos.length} of ${imageLimits.maxCount} left.${cover}`)
      } catch {
        setErrors(['That photo couldn’t be removed. Try again.'])
      } finally {
        setBusy(false)
      }
    },
    [room.id, room.photos, onChanged],
  )

  const move = useCallback(
    async (image: UploaderImage, toIndex: number) => {
      const ids = room.photos.map((photo) => photo.id).filter((id) => id !== image.id)
      ids.splice(toIndex, 0, image.id)
      setBusy(true)
      setErrors([])
      try {
        const result = await roomService.reorderPhotos(room.id, ids, room.version)
        onChanged(result.photos, result.version)
        setNote(toIndex === 0 ? 'This photo is the cover now. Guests see it first.' : `Photo moved to position ${toIndex + 1}.`)
      } catch (error) {
        if (error instanceof RoomConflict) {
          setErrors(['The photos changed since you opened this room. They’ve been reloaded; try again.'])
          onConflict()
        } else {
          setErrors(['The photo couldn’t be moved. Try again.'])
        }
      } finally {
        setBusy(false)
      }
    },
    [room.id, room.photos, room.version, onChanged, onConflict],
  )

  return { images, busy, note, errors, add, remove, move }
}
