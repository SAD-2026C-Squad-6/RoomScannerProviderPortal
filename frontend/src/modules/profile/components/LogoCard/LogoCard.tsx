import { useId } from 'react'

import { Avatar, Button, cardStyles, Spinner, StatusLine } from '@/ui'
import { cx } from '@/utils/cx'

import { useLogoUpload } from '../../hooks'
import type { Profile } from '../../types'

export interface LogoCardProps {
  profile: Profile
  onUploaded: (profile: Profile) => void
}

/** The business logo: pick, preview, then upload; Account resizes and compresses it (PP-PROFILE-M01). */
export function LogoCard({ profile, onUploaded }: LogoCardProps) {
  const inputId = useId()
  const logo = useLogoUpload({ onUploaded })
  const uploading = logo.state === 'uploading'
  const showing = logo.preview ?? profile.logoUrl

  return (
    <section aria-labelledby={`${inputId}-title`} className={cx(cardStyles.base, cardStyles.variants.raised, cardStyles.padding.md, 'flex flex-col gap-4')}>
      <h2 id={`${inputId}-title`} className="m-0 font-display text-lg font-bold tracking-title">
        Logo
      </h2>
      <div className="flex flex-wrap items-center gap-5">
        <div className={cx('relative', uploading && 'opacity-60')}>
          {showing ? (
            <img src={showing} alt={logo.preview ? 'Preview of your new logo' : `${profile.companyName} logo`} className="size-24 rounded-full border-[1.5px] border-ink object-cover" />
          ) : (
            <Avatar name={profile.companyName} size={96} />
          )}
          {uploading && (
            <span className="absolute inset-0 flex items-center justify-center">
              <Spinner size={24} />
            </span>
          )}
        </div>
        <div className="flex min-w-0 flex-1 flex-col gap-2">
          <p className="m-0 text-meta text-ink-3">JPEG or PNG, up to 5 MB. We resize it to fit 512 × 512 and compress it, so it loads fast for guests.</p>
          <div className="flex flex-wrap gap-2">
            {logo.state === 'previewing' || uploading ? (
              <>
                <Button size="md" loading={uploading} loadingText="Uploading…" onClick={() => void logo.upload()}>
                  Upload logo
                </Button>
                <Button size="md" variant="secondary" disabled={uploading} onClick={logo.cancel}>
                  Cancel
                </Button>
              </>
            ) : (
              <label htmlFor={inputId} className="inline-flex h-10 cursor-pointer items-center rounded-full border-[1.5px] border-ink bg-surface px-4 text-sm font-semibold hover:bg-hover">
                {profile.logoUrl ? 'Choose a new logo' : 'Choose a logo'}
              </label>
            )}
            <input
              id={inputId}
              type="file"
              accept="image/jpeg,image/png"
              className="sr-only"
              onChange={(event) => {
                logo.pick(event.target.files?.[0])
                event.target.value = ''
              }}
            />
          </div>
        </div>
      </div>
      {uploading && <p role="status" className="m-0 text-sm">Uploading and resizing your logo…</p>}
      {logo.error && <StatusLine tone="error">{logo.error}</StatusLine>}
      {logo.state === 'done' && !logo.error && <StatusLine>Logo saved. Guests see it beside your listings.</StatusLine>}
    </section>
  )
}
