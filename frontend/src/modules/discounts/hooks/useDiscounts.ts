import { useApiQuery } from '@/shared/hooks'

import { discountService } from '../services'
import { discountsKeys } from './keys'

/** Every package, active and cancelled (PP-DISCOUNT-S01). */
export function useDiscountPackages() {
  return useApiQuery(discountsKeys.packages, (signal) => discountService.listPackages(signal), { subject: 'package' })
}

/** Every room with its price and package, for "Rooms on a package". */
export function useRoomPolicies() {
  return useApiQuery(discountsKeys.rooms, (signal) => discountService.listRoomPolicies(signal), { subject: 'room' })
}
