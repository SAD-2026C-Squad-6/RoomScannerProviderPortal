import { useCallback, useEffect, useRef, useState } from 'react'

import { updateRoomAmenities, type Room } from '../services'
import { canEditRoom, describeRoomError, isStaleRoomError } from './roomErrors'

export type SaveStatus = 'idle' | 'saving' | 'saved' | 'error'

export interface RoomAmenitiesState {
  /** The amenities as currently chosen (saved set until the user changes it). */
  selected: string[]
  setSelected: (codes: string[]) => void
  isDirty: boolean
  canEdit: boolean
  status: SaveStatus
  error: string | null
  /** The room changed elsewhere: reload it before saving again. */
  isConflict: boolean
  save: () => Promise<void>
  /** Back to the saved set. */
  reset: () => void
}

const sameSet = (a: readonly string[], b: readonly string[]) => a.length === b.length && a.every((code) => b.includes(code))

interface Draft {
  /** The saved state the draft was started from; a new room or version starts a new draft. */
  base: string
  codes: string[]
}

/**
 * Add/remove amenities on one room (PP-ROOM-S06, M01). The whole set is sent with the room's
 * version and replaces the old set; the saved room comes back through `onSaved`.
 */
export function useRoomAmenities(room: Room, onSaved: (room: Room) => void): RoomAmenitiesState {
  const base = `${room.id}@${room.version}`
  const [draft, setDraft] = useState<Draft>({ base, codes: room.amenities })
  const [status, setStatus] = useState<SaveStatus>('idle')
  const [failure, setFailure] = useState<unknown>(null)
  const live = useRef(true)
  useEffect(() => {
    live.current = true
    return () => {
      live.current = false
    }
  }, [])

  // The room was saved or reloaded: start again from what the server holds.
  if (draft.base !== base) {
    setDraft({ base, codes: room.amenities })
    if (status === 'error') setStatus('idle')
  }
  const selected = draft.base === base ? draft.codes : room.amenities
  const canEdit = canEditRoom(room.status)
  const isDirty = !sameSet(selected, room.amenities)

  const setSelected = useCallback(
    (codes: string[]) => {
      setDraft({ base, codes })
      setStatus((current) => (current === 'saved' ? 'idle' : current))
    },
    [base],
  )

  const save = useCallback(async () => {
    if (!canEdit || !isDirty || status === 'saving') return
    setStatus('saving')
    setFailure(null)
    try {
      const saved = await updateRoomAmenities(room.id, selected, room.version)
      if (!live.current) return
      setStatus('saved')
      onSaved(saved)
    } catch (error) {
      if (!live.current) return
      setFailure(error)
      setStatus('error')
    }
  }, [canEdit, isDirty, onSaved, room.id, room.version, selected, status])

  const reset = useCallback(() => {
    setDraft({ base, codes: room.amenities })
    setFailure(null)
    setStatus('idle')
  }, [base, room.amenities])

  return {
    selected,
    setSelected,
    isDirty,
    canEdit,
    status,
    error: status === 'error' ? describeRoomError(failure, 'Amenities weren’t saved. Try again.') : null,
    isConflict: status === 'error' && isStaleRoomError(failure),
    save,
    reset,
  }
}
