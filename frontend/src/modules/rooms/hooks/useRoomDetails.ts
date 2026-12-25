import { useCallback, useState } from 'react'

import { invalidateQueries, useApiQuery } from '@/shared/hooks'

import { roomService } from '../services'
import type { Room, RoomDetails, RoomPhoto } from '../types'
import { roomsKeys } from './keys'

/** One room with Booking's price, units and discount (PP-ROOM-S03). */
export function useRoomDetails(roomId: string) {
  const query = useApiQuery(roomsKeys.room(roomId), (signal) => roomService.getRoomDetails(roomId, signal), { subject: 'room' })
  const { setData } = query
  const [reloading, setReloading] = useState(false)

  /** After a save: show what the server stored, and refresh the room list behind. */
  const applySaved = useCallback(
    (room: Room) => {
      setData((current) => (current ? { ...current, ...room } : current))
      invalidateQueries([...roomsKeys.rooms, 'list'])
    },
    [setData],
  )

  /** After a photo change, which also moves the room's version on. */
  const applyPhotos = useCallback(
    (photos: RoomPhoto[], version: number) => {
      setData((current): RoomDetails | undefined => (current ? { ...current, photos, version } : current))
      invalidateQueries([...roomsKeys.rooms, 'list'])
    },
    [setData],
  )

  /** Reads the latest room (after a version conflict) and hands it back so a form can restart from it. */
  const reload = useCallback(async (): Promise<RoomDetails | undefined> => {
    setReloading(true)
    try {
      const latest = await roomService.getRoomDetails(roomId)
      setData(() => latest)
      return latest
    } catch {
      return undefined
    } finally {
      setReloading(false)
    }
  }, [roomId, setData])

  return { ...query, applySaved, applyPhotos, reload, reloading }
}
