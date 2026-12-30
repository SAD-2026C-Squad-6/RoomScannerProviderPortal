import { useCallback, useEffect, useRef, useState } from 'react'

import { invalidateQueries } from '@/shared/hooks'

import { roomService } from '../services'
import type { ArchivedRoom } from '../types'
import { roomsKeys } from './keys'

/** pending: the room is off sale, but Booking hasn't finished closing it yet. */
export type ArchiveState = 'idle' | 'confirming' | 'archiving' | 'pending' | 'failed'

interface UseArchiveRoomOptions {
  onArchived: (room: ArchivedRoom) => void
  intervalMs?: number
}

/**
 * Archive a room after the host confirms (PP-ROOM-S04): Booking closes it to new bookings, then
 * it moves to the archive. Follows a pending archive for a moment, then leaves it to finish by itself.
 */
export function useArchiveRoom(roomId: string, { onArchived, intervalMs }: UseArchiveRoomOptions) {
  const [state, setState] = useState<ArchiveState>('idle')
  const controller = useRef<AbortController | null>(null)
  useEffect(() => () => controller.current?.abort(), [])

  const archive = useCallback(async () => {
    controller.current?.abort()
    const abort = new AbortController()
    controller.current = abort
    setState('archiving')
    let accepted = false
    try {
      const result = await roomService.archiveRoom(roomId)
      accepted = true
      const archived = result.kind === 'archived' ? result.room : await roomService.waitUntilArchived(roomId, { signal: abort.signal, intervalMs })
      if (abort.signal.aborted) return
      invalidateQueries(roomsKeys.rooms)
      invalidateQueries(roomsKeys.archived)
      setState('idle')
      onArchived(archived)
    } catch {
      if (abort.signal.aborted) return
      if (accepted) invalidateQueries(roomsKeys.rooms) // show that the room is no longer on sale
      setState(accepted ? 'pending' : 'failed')
    }
  }, [roomId, intervalMs, onArchived])

  return {
    state,
    ask: useCallback(() => setState('confirming'), []),
    cancel: useCallback(() => setState('idle'), []),
    archive,
  }
}
