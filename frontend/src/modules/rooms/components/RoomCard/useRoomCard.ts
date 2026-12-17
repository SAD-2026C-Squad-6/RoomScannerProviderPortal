import { amenityLabels, humanizeCode, roomStatusDisplay, roomTypeLabels } from '@/config/reference'

import { canEditRoom, type Room } from '../../hooks'
import type { RoomCardState } from './types'

/**
 * What every RoomCard presentation shows, derived once from the room: labels, status tone,
 * cover image. No data access; the consumer passes the room.
 */
export function useRoomCard(room: Room, selected = false, branchName: string | null = null): RoomCardState {
  const typeLabel = roomTypeLabels[room.roomType] ?? humanizeCode(room.roomType)
  const status = roomStatusDisplay[room.status] ?? { label: humanizeCode(room.status), tone: 'neutral' as const, hint: '' }
  const cover = room.images[0]

  return {
    room,
    title: room.name,
    summary: `${typeLabel} · Sleeps ${room.capacity}`,
    branchName,
    status,
    statusReason: room.status === 'DRAFT' ? room.statusReason : null,
    cover: cover ? { src: cover.thumbnailUrl, alt: `${room.name}, cover image` } : null,
    imageCount: room.images.length,
    amenityLabels: room.amenities.map((code) => amenityLabels[code] ?? humanizeCode(code)),
    editable: canEditRoom(room.status),
    selected,
  }
}
