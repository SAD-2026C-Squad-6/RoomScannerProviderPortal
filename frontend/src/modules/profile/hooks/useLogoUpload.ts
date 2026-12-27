import { useCallback, useEffect, useRef, useState } from 'react'

import { imageLimits } from '@/config/limits'
import { checkImages } from '@/headless'
import { useUpdateSessionUser } from '@/modules/auth'
import { invalidateQueries } from '@/shared/hooks'

import { LogoRejection, type LogoRejectionReason } from '../errors'
import { profileService } from '../services'
import type { Profile } from '../types'
import { profileKeys } from './keys'

export type LogoUploadState = 'idle' | 'previewing' | 'uploading' | 'done'

const logoLimits = { ...imageLimits, maxCount: 1 }

const refusals: Record<LogoRejectionReason, string> = {
  type: 'isn’t a JPEG or PNG.',
  size: 'is over 5 MB.',
  damaged: 'is damaged or incomplete. Choose another file.',
}

/**
 * Pick a logo, preview it, then upload it (PP-PROFILE-M01). Type and size are checked before
 * sending; Account resizes and compresses it and the returned URL is what's shown afterwards,
 * in the header too.
 */
export function useLogoUpload({ onUploaded }: { onUploaded: (profile: Profile) => void }) {
  const updateSessionUser = useUpdateSessionUser()
  const [state, setState] = useState<LogoUploadState>('idle')
  const [picked, setPicked] = useState<{ file: File; preview: string | null } | null>(null)
  const [error, setError] = useState<string | null>(null)
  const previewUrl = useRef<string | null>(null)

  /** Swaps the local preview, freeing the last one's memory. */
  const choose = useCallback((file: File | null) => {
    if (previewUrl.current) URL.revokeObjectURL(previewUrl.current)
    previewUrl.current = file && typeof URL.createObjectURL === 'function' ? URL.createObjectURL(file) : null
    setPicked(file ? { file, preview: previewUrl.current } : null)
  }, [])
  useEffect(() => () => {
    if (previewUrl.current) URL.revokeObjectURL(previewUrl.current)
  }, [])
  const file = picked?.file ?? null

  const pick = useCallback((picked: File | undefined) => {
    if (!picked) return
    const { rejected } = checkImages([picked], logoLimits, 0)
    if (rejected.length) {
      setError(rejected[0]!.message)
      return
    }
    setError(null)
    choose(picked)
    setState('previewing')
  }, [choose])

  const cancel = useCallback(() => {
    choose(null)
    setError(null)
    setState('idle')
  }, [choose])

  const upload = useCallback(async () => {
    if (!file) return
    setState('uploading')
    setError(null)
    try {
      const profile = await profileService.uploadLogo(file)
      invalidateQueries(profileKeys.me)
      updateSessionUser({ logoUrl: profile.logoUrl })
      choose(null)
      setState('done')
      onUploaded(profile)
    } catch (failure) {
      setState('previewing')
      if (failure instanceof LogoRejection) setError(`${file.name} ${refusals[failure.reason]}`)
      else setError('The logo couldn’t be uploaded. Check your connection and try again.')
    }
  }, [file, onUploaded, choose, updateSessionUser])

  return { state, file, preview: picked?.preview ?? null, error, pick, cancel, upload }
}
