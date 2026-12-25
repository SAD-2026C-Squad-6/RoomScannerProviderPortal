import { useState } from 'react'

import { roomLimits } from '@/config/limits'
import { useForm } from '@/headless'
import { toSubmitFailure } from '@/shared/errors'
import { validateRequired } from '@/utils/validation'

import { RoomConflict } from '../errors'
import { roomService } from '../services'
import type { Amenity, Room, RoomChanges, RoomType } from '../types'

export interface EditRoomValues {
  name: string
  type: RoomType
  capacity: string
  amenities: Amenity[]
}

const valuesOf = (room: Room): EditRoomValues => ({ name: room.name, type: room.type, capacity: String(room.capacity), amenities: [...room.amenities] })

function changesBetween(values: EditRoomValues, room: Room): RoomChanges {
  const changes: RoomChanges = {}
  if (values.name.trim() !== room.name) changes.name = values.name.trim()
  if (values.type !== room.type) changes.type = values.type
  if (Number(values.capacity) !== room.capacity) changes.capacity = Number(values.capacity)
  const amenities = [...values.amenities].sort()
  if (amenities.join() !== [...room.amenities].sort().join()) changes.amenities = values.amenities
  return changes
}

interface UseEditRoomOptions {
  room: Room
  onSaved: (room: Room) => void
}

/**
 * Edit a room's name, type, guests and amenities (PP-ROOM-S03, M01). Sends only what changed,
 * with the version last read; a newer save by someone else is reported, never overwritten.
 */
export function useEditRoom({ room, onSaved }: UseEditRoomOptions) {
  const [note, setNote] = useState<string | null>(null)
  const [conflict, setConflict] = useState(false)

  const form = useForm<EditRoomValues>({
    initialValues: valuesOf(room),
    idPrefix: 'edit-room',
    validators: {
      name: (value) =>
        validateRequired(value, 'Give the room a name guests will see.') ??
        (value.trim().length > roomLimits.nameMaxLength ? `Keep it under ${roomLimits.nameMaxLength} characters.` : null),
      capacity: (value) => {
        const text = value.trim()
        return /^\d+$/.test(text) && Number(text) >= roomLimits.minGuests && Number(text) <= roomLimits.maxGuests
          ? null
          : `A whole number, ${roomLimits.minGuests} to ${roomLimits.maxGuests}.`
      },
    },
    onSubmit: async (values) => {
      setNote(null)
      setConflict(false)
      const changes = changesBetween(values, room)
      if (Object.keys(changes).length === 0) {
        setNote('Nothing has changed yet.')
        return
      }
      try {
        onSaved(await roomService.updateRoom(room.id, changes, room.version))
        setNote('Saved. Guests see the new details now.')
      } catch (error) {
        if (error instanceof RoomConflict) {
          setConflict(true)
          return
        }
        throw error
      }
    },
    mapError: (error) => toSubmitFailure(error, { subject: 'room' }),
  })

  const dirty = Object.keys(changesBetween(form.values, room)).length > 0
  return {
    form,
    dirty,
    note: dirty ? null : note,
    conflict,
    /** Back to the saved details. */
    discard: () => {
      setNote(null)
      form.reset(valuesOf(room))
    },
    /** After reloading the latest room: start again from it. */
    restart: (latest: Room) => {
      setConflict(false)
      setNote(null)
      form.reset(valuesOf(latest))
    },
  }
}
