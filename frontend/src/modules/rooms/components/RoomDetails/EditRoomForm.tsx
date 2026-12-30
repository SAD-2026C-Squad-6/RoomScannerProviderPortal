import { useMemo } from 'react'

import { roomLimits } from '@/config/limits'
import { amenityLabels, roomTypeLabels } from '@/config/reference'
import { ChipMultiSelect, ConflictNotice, FormErrorSummary, Select, type ChipOption, type SelectOption } from '@/headless'
import { Button, Card, TextField } from '@/ui'
import { cx } from '@/utils/cx'

import { useEditRoom } from '../../hooks'
import type { Amenity, CatalogueReference, Room, RoomStatus, RoomType } from '../../types'

export interface EditRoomFormProps {
  room: Room
  reference: CatalogueReference
  onSaved: (room: Room) => void
  /** Reload the room after someone else saved it. */
  onReload: () => Promise<Room | undefined> | void
  reloading?: boolean
}

/** Why the details can't change now. The Catalogue only takes changes to a room on sale. */
const lockedText: Record<RoomStatus, string | null> = {
  'on-sale': null,
  'setting-up': 'We’re still setting up this room. Wait a moment while it’s being processed, then you can change its details.',
  refused: 'This room isn’t on sale, so its details can’t be changed. Add it again as a new room.',
  archiving: 'This room is being archived and can no longer change.',
}

/** Room details: name, type, guests and amenities (PP-ROOM-S03, S06, M01). */
export function EditRoomForm({ room, reference, onSaved, onReload, reloading }: EditRoomFormProps) {
  const { form, dirty, note, conflict, discard, restart } = useEditRoom({ room, onSaved })
  const { values, errors } = form
  const typeOptions = useMemo<SelectOption<RoomType>[]>(() => reference.roomTypes.map((type) => ({ value: type, label: roomTypeLabels[type] })), [reference.roomTypes])
  const amenityOptions = useMemo<ChipOption<Amenity>[]>(
    () => reference.amenities.map((amenity) => ({ value: amenity.code, label: amenity.label || amenityLabels[amenity.code] })),
    [reference.amenities],
  )
  const lockedBecause = lockedText[room.status]
  const locked = lockedBecause !== null

  return (
    <Card as="section" variant="raised" padding="lg" aria-labelledby="room-details-title">
      <form noValidate onSubmit={form.handleSubmit} className="flex flex-col gap-4">
        <h2 id="room-details-title" className="m-0 font-display text-xl font-bold tracking-title">
          Room details
        </h2>
        {conflict && (
          <ConflictNotice
            subject="room"
            reloading={reloading}
            onReload={async () => {
              const latest = await onReload()
              if (latest) restart(latest)
            }}
          />
        )}
        <FormErrorSummary count={form.submitted ? form.errorCount : 0} goal="save the room" message={form.formError} />
        <fieldset disabled={locked} className="m-0 flex flex-col gap-4 border-0 p-0">
          <div className="grid grid-cols-2 gap-3.5">
            <TextField className="col-span-2" label="Room name" error={errors.name} {...form.input('name')} />
            <Select label="Room type" variant="field" options={typeOptions} value={values.type} onChange={(type) => form.setValue('type', type)} disabled={locked} />
            <TextField
              label="Guests it sleeps"
              type="number"
              inputMode="numeric"
              min={roomLimits.minGuests}
              max={roomLimits.maxGuests}
              error={errors.capacity}
              {...form.input('capacity')}
            />
          </div>
          <ChipMultiSelect legend="Amenities" options={amenityOptions} value={values.amenities} onChange={(amenities) => form.setValue('amenities', amenities)} disabled={locked} />
        </fieldset>
        <div className="flex flex-wrap items-center gap-2.5 border-t-2 border-dotted border-ink pt-4">
          <Button type="submit" loading={form.submitting} loadingText="Saving…" disabled={locked}>
            Save changes
          </Button>
          {dirty && (
            <Button variant="secondary" onClick={discard}>
              Discard changes
            </Button>
          )}
          <p role="status" className={cx('m-0 text-sm empty:hidden', locked ? 'text-ink-2' : 'font-semibold text-sage-800')}>
            {lockedBecause ?? note}
          </p>
        </div>
      </form>
    </Card>
  )
}
