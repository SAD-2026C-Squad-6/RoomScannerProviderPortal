import { useCallback, useEffect, useRef, useState } from 'react'

import { imageLimits, listingCurrency, roomLimits } from '@/config/limits'
import { checkImages, useForm, type UploaderImage } from '@/headless'
import { toSubmitFailure } from '@/shared/errors'
import { useCreateKey } from '@/shared/hooks'
import { minorDigits, parseMoney } from '@/utils/money'
import { validateRequired } from '@/utils/validation'

import { roomService } from '../services'
import type { Amenity, Room, RoomType } from '../types'

export interface AddRoomValues {
  branchId: string | null
  name: string
  type: RoomType
  capacity: string
  price: string
  units: string
  amenities: Amenity[]
}

interface PickedPhoto extends UploaderImage {
  file: File
}

interface UseAddRoomOptions {
  /** Preselected branch (the one being viewed). */
  branchId: string | null
  /** After the room is saved, with the photos to add once it's on sale. */
  onSaved: (room: Room, photos: File[]) => void
}

function wholeNumber(value: string, min: number, max: number, message: string): string | null {
  const text = value.trim()
  return /^\d+$/.test(text) && Number(text) >= min && Number(text) <= max ? null : message
}

const priceScale = 10 ** minorDigits(listingCurrency)
const priceMessage = `From $${roomLimits.minPrice} to $${roomLimits.maxPrice.toLocaleString('en-US')}.`

/** Add a room to a branch with its price, units, amenities and photos (PP-ROOM-S02, S05, S06). */
export function useAddRoom({ branchId, onSaved }: UseAddRoomOptions) {
  const createKey = useCreateKey()
  const [photos, setPhotos] = useState<PickedPhoto[]>([])
  const [photoErrors, setPhotoErrors] = useState<string[]>([])
  const photosRef = useRef(photos)
  useEffect(() => {
    photosRef.current = photos
  })
  // Previews are object URLs: let them go when the form closes.
  useEffect(() => () => photosRef.current.forEach((photo) => URL.revokeObjectURL(photo.url)), [])

  const form = useForm<AddRoomValues>({
    initialValues: { branchId, name: '', type: 'DOUBLE', capacity: '2', price: '', units: '1', amenities: [] },
    idPrefix: 'room',
    validators: {
      branchId: (value) => (value ? null : 'Choose the branch this room is in.'),
      name: (value) =>
        validateRequired(value, 'Give the room a name.') ??
        (value.trim().length > roomLimits.nameMaxLength ? `Keep it under ${roomLimits.nameMaxLength} characters.` : null),
      capacity: (value) => wholeNumber(value, roomLimits.minGuests, roomLimits.maxGuests, `${roomLimits.minGuests} to ${roomLimits.maxGuests} guests.`),
      price: (value) => {
        const amount = parseMoney(value, listingCurrency)
        return amount !== null && amount >= roomLimits.minPrice * priceScale && amount <= roomLimits.maxPrice * priceScale ? null : priceMessage
      },
      units: (value) => wholeNumber(value, roomLimits.minUnits, roomLimits.maxUnits, `${roomLimits.minUnits} to ${roomLimits.maxUnits}.`),
    },
    onSubmit: async (values) => {
      const room = await roomService.createRoom(
        {
          branchId: values.branchId!,
          name: values.name.trim(),
          type: values.type,
          capacity: Number(values.capacity),
          amenities: values.amenities,
          nightlyRate: { amount: parseMoney(values.price, listingCurrency)!, currency: listingCurrency },
          units: Number(values.units),
        },
        createKey,
      )
      onSaved(
        room,
        photosRef.current.map((photo) => photo.file),
      )
    },
    mapError: (error) => toSubmitFailure(error, { subject: 'room' }),
  })

  const addPhotos = useCallback((files: File[]) => {
    const { accepted, rejected } = checkImages(files, imageLimits, photosRef.current.length)
    setPhotoErrors(rejected.map((rejection) => rejection.message))
    setPhotos((current) => [
      ...current,
      ...accepted.map((file, index) => ({ id: `${Date.now()}-${index}-${file.name}`, url: URL.createObjectURL(file), alt: file.name, file })),
    ])
  }, [])

  const removePhoto = useCallback((image: UploaderImage) => {
    URL.revokeObjectURL(image.url)
    setPhotoErrors([])
    setPhotos((current) => current.filter((photo) => photo.id !== image.id))
  }, [])

  const movePhoto = useCallback((image: UploaderImage, toIndex: number) => {
    setPhotos((current) => {
      const moving = current.find((photo) => photo.id === image.id)
      if (!moving) return current
      const next = current.filter((photo) => photo.id !== image.id)
      next.splice(toIndex, 0, moving)
      return next
    })
  }, [])

  return { form, photos, photoErrors, addPhotos, removePhoto, movePhoto }
}
