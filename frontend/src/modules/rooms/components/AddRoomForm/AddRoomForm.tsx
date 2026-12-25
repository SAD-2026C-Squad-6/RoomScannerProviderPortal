import { useId, useMemo } from 'react'

import { imageLimits, listingCurrency, roomLimits } from '@/config/limits'
import { amenityLabels, roomTypeLabels } from '@/config/reference'
import { ChipMultiSelect, FormErrorSummary, ImageUploader, Select, useFocusFirst, type ChipOption, type SelectOption } from '@/headless'
import { Button, cardStyles, TextField } from '@/ui'
import { cx } from '@/utils/cx'

import { useAddRoom } from '../../hooks'
import type { Amenity, Branch, CatalogueReference, Room, RoomType } from '../../types'

export interface AddRoomFormProps {
  branches: readonly Branch[]
  /** The branch being viewed, preselected. */
  branchId: string | null
  reference: CatalogueReference
  onSaved: (room: Room, photos: File[]) => void
  onClose: () => void
}

/** Add a room: one listing per room type, with its units, price, amenities and photos (PP-ROOM-S02, S05, S06). */
export function AddRoomForm({ branches, branchId, reference, onSaved, onClose }: AddRoomFormProps) {
  // Opened in place from a button: the first field takes focus.
  const panel = useFocusFirst<HTMLFormElement>()
  const { form, photos, photoErrors, addPhotos, removePhoto, movePhoto } = useAddRoom({ branchId, onSaved })
  const titleId = useId()
  const { values, errors } = form
  const branch = branches.find((entry) => entry.id === values.branchId)

  const branchOptions = useMemo<SelectOption<string | null>[]>(() => branches.map((entry) => ({ value: entry.id, label: entry.name })), [branches])
  const typeOptions = useMemo<SelectOption<RoomType>[]>(() => reference.roomTypes.map((type) => ({ value: type, label: roomTypeLabels[type] })), [reference.roomTypes])
  const amenityOptions = useMemo<ChipOption<Amenity>[]>(
    () => reference.amenities.map((amenity) => ({ value: amenity.code, label: amenity.label || amenityLabels[amenity.code] })),
    [reference.amenities],
  )

  return (
    <form
      ref={panel}
      noValidate
      aria-labelledby={titleId}
      onSubmit={form.handleSubmit}
      className={cx(cardStyles.base, cardStyles.variants.raised, cardStyles.padding.lg, 'flex flex-wrap gap-6')}
    >
      <div className="flex min-w-0 flex-[1_1_300px] flex-col gap-2.5">
        <h2 id={titleId} className="m-0 font-display text-2xl font-bold tracking-title">
          {branch ? `Add a room to ${branch.name}` : 'Add a room'}
        </h2>
        <p className="m-0 text-sm leading-normal text-ink-2">One listing per room type. If you have 6 identical doubles, add one room with 6 units.</p>
        <ImageUploader
          images={photos}
          limits={imageLimits}
          onAdd={addPhotos}
          onRemove={removePhoto}
          onMove={movePhoto}
          errors={photoErrors}
          subject={values.name.trim() || 'the new room'}
          note={photos.length > 0 ? 'Photos are added once the room is on sale.' : undefined}
        />
      </div>
      <div className="flex min-w-0 flex-[999_1_460px] flex-col gap-4">
        <FormErrorSummary count={form.submitted ? form.errorCount : 0} goal="save the room" message={form.formError} />
        <div className="max-w-xs">
          <Select
            label="Branch"
            variant="field"
            options={branchOptions}
            value={values.branchId}
            onChange={(value) => form.setValue('branchId', value)}
            placeholder="Choose a branch"
          />
          {errors.branchId && <p className="m-0 mt-1.5 text-meta font-medium text-danger">{errors.branchId}</p>}
        </div>
        <div className="grid grid-cols-2 gap-3.5 md:grid-cols-4">
          <TextField className="col-span-2" label="Room name" placeholder="Deluxe Double" error={errors.name} {...form.input('name')} />
          <div className="col-span-2">
            <Select label="Room type" variant="field" options={typeOptions} value={values.type} onChange={(value) => form.setValue('type', value)} />
          </div>
          <TextField label="Guests it sleeps" type="number" inputMode="numeric" min={roomLimits.minGuests} max={roomLimits.maxGuests} error={errors.capacity} {...form.input('capacity')} />
          <TextField label={`Price a night (${listingCurrency})`} inputMode="decimal" placeholder="45" error={errors.price} {...form.input('price')} />
          <TextField label="Units" type="number" inputMode="numeric" min={roomLimits.minUnits} max={roomLimits.maxUnits} hint="Identical rooms of this type." error={errors.units} {...form.input('units')} />
        </div>
        <ChipMultiSelect legend="Amenities" options={amenityOptions} value={values.amenities} onChange={(amenities) => form.setValue('amenities', amenities)} />
        <div className="flex flex-wrap gap-2.5 border-t-2 border-dotted border-ink pt-4">
          <Button type="submit" loading={form.submitting} loadingText="Saving…">
            Save room
          </Button>
          <Button variant="secondary" onClick={onClose}>
            Close
          </Button>
        </div>
      </div>
    </form>
  )
}
