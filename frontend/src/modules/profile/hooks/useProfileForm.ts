import { countryForDialCode, dialCodes, findCountry } from '@/config/countries'
import { useForm } from '@/headless'
import { businessDetailsValidators, toBusinessDetails, useUpdateSessionUser, type BusinessDetailsValues } from '@/modules/auth'
import { toSubmitFailure } from '@/shared/errors'
import { invalidateQueries } from '@/shared/hooks'
import { splitInternationalPhone } from '@/utils/validation'

import { ProfileConflict } from '../errors'
import { profileService } from '../services'
import type { Profile, ProviderCategory } from '../types'
import { profileKeys } from './keys'

export interface ProfileFormValues extends BusinessDetailsValues {
  category: ProviderCategory | null
}

/** The stored profile as the form's fields: the phone split into its country code and number. */
export function profileFormValues(profile: Profile): ProfileFormValues {
  const split = splitInternationalPhone(profile.phone, dialCodes)
  const ownCode = findCountry(profile.country)?.dialCode
  const dialCountry = split ? (ownCode === split.dialCode ? profile.country : (countryForDialCode(split.dialCode)?.code ?? null)) : null
  return {
    companyName: profile.companyName,
    country: profile.country,
    dialCountry,
    phoneNumber: split?.number ?? profile.phone,
    address: profile.address,
    category: profile.category,
  }
}

interface UseProfileFormOptions {
  profile: Profile
  onSaved: (profile: Profile) => void
  /** Someone saved the profile elsewhere: the page offers a reload. */
  onConflict: () => void
}

/**
 * Edit the business details with the rules used at sign-up (PP-PROFILE-S01). Shows what Account
 * stored afterwards, and keeps the name in the header in step.
 */
export function useProfileForm({ profile, onSaved, onConflict }: UseProfileFormOptions) {
  const updateSessionUser = useUpdateSessionUser()
  return useForm<ProfileFormValues>({
    initialValues: profileFormValues(profile),
    idPrefix: 'profile',
    validators: {
      ...businessDetailsValidators<ProfileFormValues>(),
      category: (value) => (value ? null : 'Choose the type of place.'),
    },
    onSubmit: async (values) => {
      const saved = await profileService.updateProfile({ ...toBusinessDetails(values), country: values.country!, category: values.category! }, profile.version)
      invalidateQueries(profileKeys.me)
      updateSessionUser({ companyName: saved.companyName, countryOfResidence: saved.country })
      onSaved(saved)
    },
    mapError: (error) => {
      if (error instanceof ProfileConflict) {
        onConflict()
        return { fields: {}, message: 'This profile changed elsewhere. Reload to see the latest, then make your change again.' }
      }
      return toSubmitFailure(error, { subject: 'profile' })
    },
  })
}
