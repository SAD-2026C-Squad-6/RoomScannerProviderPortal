import { useApiQuery } from '@/shared/hooks'

import { pmsService } from '../services'
import { profileKeys } from './keys'

/** The PMS plan's status and paid year (PP-PMS-S01). */
export function usePmsPlan() {
  return useApiQuery(profileKeys.pms, (signal) => pmsService.getPlan(signal), { subject: 'plan' })
}
