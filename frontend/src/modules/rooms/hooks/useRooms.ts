import { useCallback, useEffect, useRef, useState } from 'react'

import { listRooms, type Room } from '../services'
import { describeRoomError } from './roomErrors'

export type RoomsStatus = 'loading' | 'success' | 'error'

export interface RoomsState {
  rooms: Room[]
  status: RoomsStatus
  error: string | null
  hasMore: boolean
  loadingMore: boolean
  loadMoreError: string | null
  loadMore: () => void
  reload: () => void
  /** Puts a fresher copy of one room into the list (after an edit in the details panel). */
  replaceRoom: (room: Room) => void
}

interface ListState {
  key: string
  rooms: Room[]
  nextCursor: string | null
  status: RoomsStatus
  error: string | null
}

/** The provider's rooms, optionally for one branch, one cursor page at a time ("Load more"). */
export function useRooms(branchId: string | null): RoomsState {
  const [attempt, setAttempt] = useState(0)
  const key = `${branchId ?? '*'}#${attempt}`
  const [list, setList] = useState<ListState>({ key, rooms: [], nextCursor: null, status: 'loading', error: null })
  const [loadingMore, setLoadingMore] = useState(false)
  const [loadMoreError, setLoadMoreError] = useState<string | null>(null)
  const moreController = useRef<AbortController | null>(null)

  if (list.key !== key) {
    setList({ key, rooms: [], nextCursor: null, status: 'loading', error: null })
    setLoadingMore(false)
    setLoadMoreError(null)
  }

  useEffect(() => {
    const controller = new AbortController()
    moreController.current?.abort()
    listRooms({ branchId }, controller.signal).then(
      (page) => {
        if (!controller.signal.aborted) setList({ key, rooms: page.rooms, nextCursor: page.nextCursor, status: 'success', error: null })
      },
      (error: unknown) => {
        if (!controller.signal.aborted)
          setList({ key, rooms: [], nextCursor: null, status: 'error', error: describeRoomError(error, 'Rooms can’t load right now. Try again.') })
      },
    )
    return () => controller.abort()
  }, [branchId, key])

  useEffect(() => () => moreController.current?.abort(), [])

  const loadMore = useCallback(() => {
    if (list.status !== 'success' || list.nextCursor === null || loadingMore) return
    const controller = new AbortController()
    moreController.current = controller
    const forKey = list.key
    setLoadingMore(true)
    setLoadMoreError(null)
    listRooms({ branchId, cursor: list.nextCursor }, controller.signal).then(
      (page) => {
        if (controller.signal.aborted) return
        setList((current) => {
          if (current.key !== forKey) return current
          const known = new Set(current.rooms.map((room) => room.id))
          return { ...current, rooms: [...current.rooms, ...page.rooms.filter((room) => !known.has(room.id))], nextCursor: page.nextCursor }
        })
        setLoadingMore(false)
      },
      (error: unknown) => {
        if (controller.signal.aborted) return
        setLoadMoreError(describeRoomError(error, 'More rooms can’t load right now. Try again.'))
        setLoadingMore(false)
      },
    )
  }, [branchId, list.key, list.nextCursor, list.status, loadingMore])

  const reload = useCallback(() => setAttempt((n) => n + 1), [])

  const replaceRoom = useCallback((room: Room) => {
    setList((current) => ({
      ...current,
      rooms: current.rooms.map((existing) => (existing.id === room.id ? { ...existing, ...room, sellable: existing.sellable } : existing)),
    }))
  }, [])

  return {
    rooms: list.rooms,
    status: list.status,
    error: list.error,
    hasMore: list.status === 'success' && list.nextCursor !== null,
    loadingMore,
    loadMoreError,
    loadMore,
    reload,
    replaceRoom,
  }
}
