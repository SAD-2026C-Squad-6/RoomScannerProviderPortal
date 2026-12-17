import { useCallback } from 'react'

import { useApiQuery } from '@/shared/hooks/useApiQuery'

import { getRoom, type Room } from '../services'
import { describeRoomError, isMissingRoomError } from './roomErrors'

export interface RoomDetailsState {
  room: Room | undefined
  status: 'idle' | 'loading' | 'success' | 'error'
  error: string | null
  /** 404: show "not in your catalogue" in place of the page. */
  notFound: boolean
  isRefreshing: boolean
  reload: () => void
  /** Merges an edit's response (new amenities, images, version) into the open room. */
  applyChange: (change: Partial<Room>) => Room | undefined
}

/** One room opened by ID, with Booking's sellable snapshot. */
export function useRoomDetails(roomId: string | null): RoomDetailsState {
  const query = useApiQuery<Room>(roomId === null ? null : `room:${roomId}`, (signal) => getRoom(roomId ?? '', signal))
  const { setData, data } = query

  const applyChange = useCallback(
    (change: Partial<Room>) => {
      if (!data) return undefined
      const next = { ...data, ...change }
      setData(next)
      return next
    },
    [data, setData],
  )

  return {
    room: query.data,
    status: query.status,
    error: query.status === 'error' ? describeRoomError(query.error) : null,
    notFound: query.status === 'error' && isMissingRoomError(query.error),
    isRefreshing: query.isFetching && query.data !== undefined,
    reload: query.reload,
    applyChange,
  }
}
