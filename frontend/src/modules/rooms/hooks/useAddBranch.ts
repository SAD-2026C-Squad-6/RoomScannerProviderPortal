import { useForm } from '@/headless'
import { toSubmitFailure } from '@/shared/errors'
import { invalidateQueries, useCreateKey } from '@/shared/hooks'
import { validateRequired } from '@/utils/validation'

import { catalogueService } from '../services'
import type { Branch } from '../types'
import { roomsKeys } from './keys'

export interface AddBranchValues {
  name: string
  city: string | null
  address: string
}

interface UseAddBranchOptions {
  /** Existing branches, so a repeated name is caught before sending. */
  branches: readonly Branch[]
  onAdded: (branch: Branch) => void
}

/** Add a branch in a sub-region city (PP-ROOM-S01). */
export function useAddBranch({ branches, onAdded }: UseAddBranchOptions) {
  const createKey = useCreateKey()
  return useForm<AddBranchValues>({
    initialValues: { name: '', city: null, address: '' },
    idPrefix: 'branch',
    validators: {
      name: (value) => {
        const name = value.trim()
        if (!name) return 'Give the branch a name guests will see.'
        return branches.some((branch) => branch.name.toLowerCase() === name.toLowerCase()) ? 'You already have a branch with this name.' : null
      },
      city: (value) => (value ? null : 'Choose the city the branch is in.'),
      address: (value) => validateRequired(value, 'Enter the street address guests arrive at.'),
    },
    onSubmit: async (values) => {
      const branch = await catalogueService.createBranch({ name: values.name.trim(), address: values.address.trim(), cityId: values.city! }, createKey)
      invalidateQueries(roomsKeys.branches)
      onAdded(branch)
    },
    mapError: (error) => toSubmitFailure(error, { subject: 'branch' }),
  })
}
