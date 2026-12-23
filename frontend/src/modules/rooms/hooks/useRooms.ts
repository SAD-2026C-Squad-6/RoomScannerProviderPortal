import { useCursorList } from '@/shared/hooks'

import { roomService } from '../services'
import type { Room } from '../types'
import { roomsKeys } from './keys'

/** Rooms for one branch or all of them, a page at a time (PP-ROOM-S03). */
export function useRooms(branchId: string | 'all') {
  return useCursorList<Room>(
    [...roomsKeys.rooms, 'list', branchId],
    (cursor, signal) => roomService.listRooms({ branchId: branchId === 'all' ? undefined : branchId, cursor, signal }),
    { subject: 'room' },
  )
}
