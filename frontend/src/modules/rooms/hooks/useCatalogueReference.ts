import { useApiQuery } from '@/shared/hooks/useApiQuery'

import { getRoomReferenceData, listBranches, type AmenityOption, type Branch } from '../services'
import { describeRoomError } from './roomErrors'

export interface BranchesState {
  branches: Branch[]
  status: 'idle' | 'loading' | 'success' | 'error'
  error: string | null
  reload: () => void
}

/** The provider's branches, for the branch filter. */
export function useBranches(): BranchesState {
  const query = useApiQuery('branches', listBranches)
  return {
    branches: query.data ?? [],
    status: query.status,
    error: query.status === 'error' ? describeRoomError(query.error, 'Branches can’t load right now. Try again.') : null,
    reload: query.reload,
  }
}

export interface AmenityOptionsState {
  options: AmenityOption[]
  status: 'idle' | 'loading' | 'success' | 'error'
  error: string | null
  reload: () => void
}

/** The fixed amenity list from reference data (PP-ROOM-S06), so it can change without a release. */
export function useAmenityOptions(): AmenityOptionsState {
  const query = useApiQuery('reference-data', getRoomReferenceData)
  return {
    options: query.data?.amenities ?? [],
    status: query.status,
    error: query.status === 'error' ? describeRoomError(query.error, 'The amenity list can’t load right now. Try again.') : null,
    reload: query.reload,
  }
}
