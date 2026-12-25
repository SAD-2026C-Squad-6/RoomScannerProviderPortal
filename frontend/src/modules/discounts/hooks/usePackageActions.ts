import { roomsKeys } from '@/modules/rooms'
import { useApiMutation } from '@/shared/hooks'

import { discountService } from '../services'
import { discountsKeys } from './keys'

/** Cancel a package: its rooms go back to full price for new quotes; bookings keep their price. */
export function useCancelPackage() {
  return useApiMutation((id: string) => discountService.cancelPackage(id), { invalidates: [discountsKeys.all, roomsKeys.all], subject: 'package' })
}

/** Put one package on a room, replacing its current one, or take it off (null). */
export function useAssignPackage(roomId: string) {
  return useApiMutation((packageId: string | null) => discountService.assignPackage(roomId, packageId), {
    invalidates: [discountsKeys.all, roomsKeys.room(roomId)],
    subject: 'room',
  })
}
