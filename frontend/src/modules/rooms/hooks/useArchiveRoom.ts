import { useCallback, useEffect, useRef, useState } from 'react'

import { invalidateQueries } from '@/shared/hooks'

import { roomService } from '../services'
import type { ArchivedRoom } from '../types'
import { roomsKeys } from './keys'

export type ArchiveState = 'idle' | 'confirming' | 'archiving' | 'failed'

interface UseArchiveRoomOptions {
  onArchived: (room: ArchivedRoom) => void
  intervalMs?: number
}

/**
 * Archive a room after the host confirms (PP-ROOM-S04): Booking closes it to new bookings, then
 * it moves to the archive. Follows a pending archive until it's done.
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
    try {
      const result = await roomService.archiveRoom(roomId)
      const archived = result.kind === 'archived' ? result.room : await roomService.waitUntilArchived(roomId, { signal: abort.signal, intervalMs })
      if (abort.signal.aborted) return
      invalidateQueries(roomsKeys.rooms)
      invalidateQueries(roomsKeys.archived)
      setState('idle')
      onArchived(archived)
    } catch {
      if (!abort.signal.aborted) setState('failed')
    }
  }, [roomId, intervalMs, onArchived])

  return {
    state,
    ask: useCallback(() => setState('confirming'), []),
    cancel: useCallback(() => setState('idle'), []),
    archive,
  }
}
