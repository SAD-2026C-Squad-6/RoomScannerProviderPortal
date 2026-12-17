import { useCallback, useEffect, useRef, useState } from 'react'

import { ROOM_IMAGE_MAX } from '@/config/limits'

import { ApiErrorCode, deleteRoomImage, isApiError, reorderRoomImages, uploadRoomImage, type Room, type RoomImages } from '../services'
import { canEditRoom, describeRoomError, describeUploadError, isStaleRoomError } from './roomErrors'

interface Failure {
  error: unknown
  /** Set for an upload, so the message can name the file. */
  fileName?: string
}

export interface GalleryImage {
  id: string
  src: string
  fullSrc: string
  alt: string
}

export interface RoomImagesState {
  images: GalleryImage[]
  maxImages: number
  canEdit: boolean
  /** Files still being sent, in order. */
  uploadQueue: string[]
  /** Images with a delete or reorder in flight. */
  busyIds: string[]
  isBusy: boolean
  errors: string[]
  isConflict: boolean
  clearErrors: () => void
  upload: (files: File[]) => Promise<void>
  remove: (imageId: string) => Promise<void>
  reorder: (imageIds: string[]) => Promise<void>
}

/**
 * Gallery behaviour for one room (PP-ROOM-S05): upload one file at a time (each answer carries
 * the room's new version), delete, and reorder (first = cover). The server's answer is passed to
 * `onChange` so the room, the card and the list stay in step.
 */
export function useRoomImages(room: Room, onChange: (change: Pick<Room, 'images'> & Partial<Pick<Room, 'version'>>) => void): RoomImagesState {
  const [uploadQueue, setUploadQueue] = useState<string[]>([])
  const [busyIds, setBusyIds] = useState<string[]>([])
  const [failures, setFailures] = useState<Failure[]>([])
  const live = useRef(true)
  // The latest version, also between an answer and the re-render it causes (back-to-back reorders).
  const versionRef = useRef(room.version)
  useEffect(() => {
    versionRef.current = room.version
  }, [room.version])
  useEffect(() => {
    live.current = true
    return () => {
      live.current = false
    }
  }, [])

  const apply = useCallback(
    (result: RoomImages) => {
      if (result.version !== null) versionRef.current = result.version
      onChange(result.version === null ? { images: result.images } : { images: result.images, version: result.version })
    },
    [onChange],
  )

  const fail = useCallback((error: unknown, fileName?: string) => {
    if (!live.current) return
    setFailures((current) => [...current, { error, fileName }])
  }, [])

  const upload = useCallback(
    async (files: File[]) => {
      if (files.length === 0) return
      setUploadQueue((queue) => [...queue, ...files.map((file) => file.name)])
      for (const [index, file] of files.entries()) {
        let roomIsFull = false
        try {
          apply(await uploadRoomImage(room.id, file))
        } catch (error) {
          fail(error, file.name)
          roomIsFull = isApiError(error) && error.code === ApiErrorCode.IMAGE_LIMIT_REACHED
        }
        // A full room refuses the rest the same way, so they are dropped rather than sent.
        const done = roomIsFull ? files.length - index : 1
        if (live.current) setUploadQueue((queue) => queue.slice(done))
        if (roomIsFull) return
      }
    },
    [apply, fail, room.id],
  )

  const withBusy = useCallback(async (ids: string[], action: () => Promise<RoomImages>) => {
    setBusyIds((current) => [...current, ...ids])
    try {
      apply(await action())
    } catch (error) {
      fail(error)
    } finally {
      if (live.current) setBusyIds((current) => current.filter((id) => !ids.includes(id)))
    }
  }, [apply, fail])

  const remove = useCallback((imageId: string) => withBusy([imageId], () => deleteRoomImage(room.id, imageId)), [room.id, withBusy])

  const reorder = useCallback(
    (imageIds: string[]) => withBusy(imageIds, () => reorderRoomImages(room.id, imageIds, versionRef.current)),
    [room.id, withBusy],
  )

  const errors = failures.map(({ error, fileName }) =>
    fileName
      ? describeUploadError(fileName, error)
      : describeRoomError(error, 'The photos could not be updated. Try again.'),
  )

  return {
    images: room.images.map((image, index) => ({
      id: image.id,
      src: image.thumbnailUrl,
      fullSrc: image.fullUrl,
      alt: `${room.name}, photo ${index + 1}${index === 0 ? ' (cover)' : ''}`,
    })),
    maxImages: ROOM_IMAGE_MAX,
    canEdit: canEditRoom(room.status),
    uploadQueue,
    busyIds,
    isBusy: uploadQueue.length > 0 || busyIds.length > 0,
    errors,
    isConflict: failures.some(({ error }) => isStaleRoomError(error)),
    clearErrors: () => setFailures([]),
    upload,
    remove,
    reorder,
  }
}
