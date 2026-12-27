import { countryForDialCode, findCountry } from '@/config/countries'
import { useForm } from '@/headless'
import { businessDetailsValidators, useUpdateSessionUser, type BusinessDetailsValues } from '@/modules/auth'
import { toSubmitFailure } from '@/shared/errors'
import { invalidateQueries } from '@/shared/hooks'
import { phoneDigits } from '@/utils/validation'

import { ProfileConflict } from '../errors'
import { profileService } from '../services'
import type { Profile, ProfileChanges, ProviderCategory } from '../types'
import { profileKeys } from './keys'

export interface ProfileFormValues extends BusinessDetailsValues {
  category: ProviderCategory | null
}

/** The stored profile as the form's fields. Countries can share a dial code: the host's own country goes first. */
export function profileFormValues(profile: Profile): ProfileFormValues {
  const ownCode = findCountry(profile.country)?.dialCode
  const { dialCode, number } = profile.phone
  const dialCountry = ownCode === dialCode ? profile.country : (countryForDialCode(dialCode)?.code ?? null)
  return {
    companyName: profile.companyName,
    country: profile.country,
    dialCountry,
    phoneNumber: number,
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
      const changes: ProfileChanges = {
        companyName: values.companyName.trim(),
        phone: { dialCode: findCountry(values.dialCountry)!.dialCode, number: phoneDigits(values.phoneNumber) },
        address: values.address.trim(),
        country: values.country!,
        category: values.category!,
      }
      const saved = await profileService.updateProfile(changes, profile.version)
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
