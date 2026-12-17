import { endpoints, requestPolicies } from '@/config/endpoints'
import { http } from '@/shared/http'

import { toRoomImages } from './mappers'
import type { ListingRoomImagesDto, RoomImages } from './types'

function toImages(dto: ListingRoomImagesDto): RoomImages {
  return { images: toRoomImages(dto.images), version: dto.version ?? null }
}

/** POST multipart `file` (JPEG/PNG ≤ 5 MB). New images go last. Not resent: it would add a duplicate. */
export async function uploadRoomImage(roomId: string, file: File): Promise<RoomImages> {
  const form = new FormData()
  form.append('file', file)
  return toImages(await http.post<ListingRoomImagesDto>(endpoints.catalogue.roomImages(roomId), form, requestPolicies.imageUpload))
}

/** DELETE one image; the answer is the room's remaining images. */
export async function deleteRoomImage(roomId: string, imageId: string): Promise<RoomImages> {
  return toImages(await http.delete<ListingRoomImagesDto>(endpoints.catalogue.roomImage(roomId, imageId)))
}

/** PUT the new order: every image ID exactly once, first = cover, with the version last read. */
export async function reorderRoomImages(roomId: string, imageIds: readonly string[], version: number): Promise<RoomImages> {
  return toImages(
    await http.put<ListingRoomImagesDto>(endpoints.catalogue.roomImageOrder(roomId), { imageIds: [...imageIds], version }),
  )
}
