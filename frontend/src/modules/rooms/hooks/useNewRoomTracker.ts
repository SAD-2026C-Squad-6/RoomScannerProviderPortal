import { useCallback, useState } from 'react'

import { invalidateQueries } from '@/shared/hooks'

import { roomService } from '../services'
import type { Room } from '../types'
import { roomsKeys } from './keys'

export type NewRoomProgress =
  | { stage: 'setting-up'; room: Room }
  | { stage: 'adding-photos'; room: Room; done: number; total: number }
  | { stage: 'on-sale'; room: Room; photosAdded: number; photosFailed: string[] }
  | { stage: 'refused'; room: Room }
  | { stage: 'still-setting-up'; room: Room; photosLeft: number }

const isWorking = ({ stage }: NewRoomProgress) => stage === 'setting-up' || stage === 'adding-photos'

/**
 * Follows just-saved rooms: waits for Booking to put each one on sale (or refuse it), then adds the
 * photos picked in its form, which the Catalogue accepts only for rooms on sale. The photos exist
 * only in this browser, so the work carries on while the host opens another form or page.
 */
export function useNewRoomTracker({ intervalMs }: { intervalMs?: number } = {}) {
  /** One entry per room, oldest first. */
  const [rooms, setRooms] = useState<NewRoomProgress[]>([])

  const track = useCallback(
    async (room: Room, photos: readonly File[]) => {
      const update = (next: NewRoomProgress) => setRooms((current) => current.map((entry) => (entry.room.id === room.id ? next : entry)))
      setRooms((current) => [...current, { stage: 'setting-up', room }])
      invalidateQueries(roomsKeys.rooms)
      let settled: Room
      try {
        settled = await roomService.waitUntilSettled(room.id, { intervalMs })
      } catch {
        update({ stage: 'still-setting-up', room, photosLeft: photos.length })
        return
      }
      if (settled.status === 'refused') {
        update({ stage: 'refused', room: settled })
      } else if (settled.status !== 'on-sale') {
        update({ stage: 'still-setting-up', room: settled, photosLeft: photos.length })
      } else {
        const failed: string[] = []
        for (const [index, file] of photos.entries()) {
          update({ stage: 'adding-photos', room: settled, done: index, total: photos.length })
          try {
            await roomService.addPhoto(settled.id, file)
          } catch {
            failed.push(file.name)
          }
        }
        update({ stage: 'on-sale', room: settled, photosAdded: photos.length - failed.length, photosFailed: failed })
      }
      invalidateQueries(roomsKeys.rooms)
    },
    [intervalMs],
  )

  /** Takes away the rooms that are done. One still being set up stays until it is. */
  const clear = useCallback(() => setRooms((current) => current.filter(isWorking)), [])

  return { rooms, track, clear }
}
