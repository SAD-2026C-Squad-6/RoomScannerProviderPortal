import { useCallback, useEffect, useRef, useState } from 'react'

import { invalidateQueries } from '@/shared/hooks'

import { roomService } from '../services'
import type { Room } from '../types'
import { roomsKeys } from './keys'

export type NewRoomProgress =
  | { stage: 'setting-up'; room: Room }
  | { stage: 'adding-photos'; room: Room; done: number; total: number }
  | { stage: 'on-sale'; room: Room; photosAdded: number; photosFailed: string[] }
  | { stage: 'refused'; room: Room }
  | { stage: 'still-setting-up'; room: Room }

/**
 * Follows a just-saved room: waits for Booking to put it on sale (or refuse it), then adds the
 * photos picked in the form, which the Catalogue accepts only for rooms on sale.
 */
export function useNewRoomTracker({ intervalMs }: { intervalMs?: number } = {}) {
  const [progress, setProgress] = useState<NewRoomProgress | null>(null)
  const controller = useRef<AbortController | null>(null)
  useEffect(() => () => controller.current?.abort(), [])

  const track = useCallback(
    async (room: Room, photos: readonly File[]) => {
      controller.current?.abort()
      const abort = new AbortController()
      controller.current = abort
      const update = (next: NewRoomProgress) => {
        if (!abort.signal.aborted) setProgress(next)
      }
      update({ stage: 'setting-up', room })
      invalidateQueries(roomsKeys.rooms)
      let settled: Room
      try {
        settled = await roomService.waitUntilSettled(room.id, { signal: abort.signal, intervalMs })
      } catch {
        update({ stage: 'still-setting-up', room })
        return
      }
      if (settled.status === 'refused') {
        update({ stage: 'refused', room: settled })
      } else if (settled.status !== 'on-sale') {
        update({ stage: 'still-setting-up', room: settled })
      } else {
        const failed: string[] = []
        for (const [index, file] of photos.entries()) {
          if (abort.signal.aborted) return
          update({ stage: 'adding-photos', room: settled, done: index, total: photos.length })
          try {
            await roomService.addPhoto(settled.id, file)
          } catch {
            failed.push(file.name)
          }
        }
        update({ stage: 'on-sale', room: settled, photosAdded: photos.length - failed.length, photosFailed: failed })
      }
      if (!abort.signal.aborted) invalidateQueries(roomsKeys.rooms)
    },
    [intervalMs],
  )

  const clear = useCallback(() => {
    controller.current?.abort()
    setProgress(null)
  }, [])

  return { progress, track, clear }
}
