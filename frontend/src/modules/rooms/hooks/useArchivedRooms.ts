import { useCursorList } from '@/shared/hooks'

import { roomService } from '../services'
import type { ArchivedRoom } from '../types'
import { roomsKeys } from './keys'

/** Rooms taken off sale, newest first, read-only (PP-ROOM-S04). */
export function useArchivedRooms() {
  return useCursorList<ArchivedRoom>(roomsKeys.archived, (cursor, signal) => roomService.listArchivedRooms({ cursor, signal }), { subject: 'room' })
}
