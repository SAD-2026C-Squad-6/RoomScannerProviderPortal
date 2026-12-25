import { useApiQuery } from '@/shared/hooks'

import { catalogueService } from '../services'
import { roomsKeys } from './keys'

/** The provider's branches (PP-ROOM-S01). */
export function useBranches() {
  return useApiQuery(roomsKeys.branches, (signal) => catalogueService.listBranches(signal), { subject: 'branch' })
}
