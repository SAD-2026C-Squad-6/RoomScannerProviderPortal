import { useEffect, useRef, useState } from 'react'

import { AsyncContent } from '@/headless'
import { useAuthSession, useLogout } from '@/modules/auth'
import { LogoCard, PmsPlanCard, ProfileForm, useProfile, type Profile } from '@/modules/profile'
import { Button, cardStyles, Notice, PageHeader, Skeleton, StatusLine } from '@/ui'
import { cx } from '@/utils/cx'

/**
 * Your business (design "Your business"): details, logo, the PMS plan and signing out
 * (PP-PROFILE-S01, M01; PP-PMS-S01).
 * After a save the form shows what Account stored (U01).
 */
export default function ProfilePage() {
  const profile = useProfile()
  const { user } = useAuthSession()
  const { logout, pending: signingOut, error: signOutError } = useLogout()
  const [saves, setSaves] = useState(0)
  const [justSaved, setJustSaved] = useState(false)
  const [reloads, setReloads] = useState(0)
  const [conflict, setConflict] = useState(false)
  const savedNote = useRef<HTMLDivElement>(null)
  // A save starts the form again from what Account stored; focus goes to the line that says so.
  useEffect(() => {
    if (saves > 0) savedNote.current?.focus()
  }, [saves])
  // After Reload, the form starts again only once the latest profile has arrived.
  const [awaitingReload, setAwaitingReload] = useState(false)
  const reloading = awaitingReload && profile.fetching

  const showStored = (stored: Profile) => {
    setAwaitingReload(false)
    profile.setData(() => stored)
  }

  return (
    <div className="flex flex-col gap-6">
      <PageHeader title="Your business" description="What guests and Customer Portal see about you." />
      <AsyncContent status={profile.status} error={profile.error} onRetry={profile.refetch}>
        {profile.data && (
          <div className="flex flex-wrap items-start gap-7">
            <div className="flex min-w-0 flex-[999_1_560px] flex-col gap-4">
              {conflict && (
                <Notice
                  tone="error"
                  actions={
                    <Button
                      variant="secondary"
                      size="md"
                      onClick={() => {
                        setConflict(false)
                        setAwaitingReload(true)
                        setReloads((count) => count + 1)
                        profile.refetch()
                      }}
                    >
                      Reload
                    </Button>
                  }
                >
                  This profile changed elsewhere. Reload to see the latest.
                </Notice>
              )}
              {justSaved && (
                <div ref={savedNote} tabIndex={-1} className="outline-none">
                  <StatusLine>Saved. This is what your account holds now.</StatusLine>
                </div>
              )}
              {reloading ? (
                <Skeleton className="h-96 rounded-card" />
              ) : (
                <ProfileForm
                  key={`${saves}:${reloads}`}
                  profile={profile.data}
                  onSaved={(stored) => {
                    showStored(stored)
                    setReloads(0)
                    setSaves((count) => count + 1)
                    setJustSaved(true)
                  }}
                  onSubmit={() => setJustSaved(false)}
                  onConflict={() => setConflict(true)}
                />
              )}
            </div>
            <div className="flex min-w-0 flex-[1_1_320px] flex-col gap-6">
              <LogoCard profile={profile.data} onUploaded={showStored} />
              <PmsPlanCard />
              <section aria-labelledby="signed-in" className={cx(cardStyles.base, cardStyles.variants.raised, cardStyles.padding.md, 'flex flex-col gap-3')}>
                <h2 id="signed-in" className="m-0 font-display text-lg font-bold tracking-title">
                  Signed in as {user?.email ?? profile.data.email}
                </h2>
                <div>
                  <Button variant="secondary" loading={signingOut} loadingText="Signing out…" onClick={() => void logout()}>
                    Sign out
                  </Button>
                </div>
                {signOutError && <StatusLine tone="error">{signOutError}</StatusLine>}
              </section>
            </div>
          </div>
        )}
      </AsyncContent>
    </div>
  )
}
