import { useCallback, useState } from 'react'

import { roomService } from '../services'
import type { Sellable } from '../types'

export type RoomPriceState = 'idle' | 'checking' | 'still-missing'

interface UseRoomPriceOptions {
  onFound: (sellable: Sellable) => void
}

/** Asks for the price again when a room on sale has none (PP-ROOM-S03). */
export function useRoomPrice(roomId: string, { onFound }: UseRoomPriceOptions) {
  const [state, setState] = useState<RoomPriceState>('idle')

  const refresh = useCallback(async () => {
    setState('checking')
    try {
      const { sellable } = await roomService.getRoomDetails(roomId)
      if (sellable) onFound(sellable)
      setState(sellable ? 'idle' : 'still-missing')
    } catch {
      setState('still-missing')
    }
  }, [roomId, onFound])

  return { state, refresh }
}
