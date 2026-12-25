import { useApiQuery } from '@/shared/hooks'

import { catalogueService } from '../services'
import { roomsKeys } from './keys'

/** Cities, room types and amenities the forms choose from. */
export function useCatalogueReference() {
  return useApiQuery(roomsKeys.reference, (signal) => catalogueService.getReference(signal), { subject: 'room' })
}
