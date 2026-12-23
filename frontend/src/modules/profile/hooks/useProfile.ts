import { useApiQuery } from '@/shared/hooks'

import { profileService } from '../services'
import { profileKeys } from './keys'

/** The provider's stored details (PP-PROFILE-S01). */
export function useProfile() {
  return useApiQuery(profileKeys.me, (signal) => profileService.getProfile(signal), { subject: 'profile' })
}
