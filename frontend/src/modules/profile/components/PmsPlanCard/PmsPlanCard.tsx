import { useId } from 'react'
import { useNavigate } from 'react-router-dom'

import { pmsPlanStatusDisplay } from '@/config/reference'
import { Badge, Button, cardStyles, Skeleton, StatusLine } from '@/ui'
import { cx } from '@/utils/cx'
import { formatDate } from '@/utils/dates'
import { formatMoney } from '@/utils/money'

import { usePmsCheckout, usePmsPlan } from '../../hooks'

/** Full URLs leave for the payment page; app paths (the mock checkout) stay in the app. */
function useLeaveFor() {
  const navigate = useNavigate()
  return (url: string) => {
    if (url.startsWith('/')) navigate(url)
    else window.location.assign(url)
  }
}

/**
 * The PMS plan on Your business (PP-PMS-S01): its status and paid year, and paying for it
 * through the payment sandbox. Sharing rooms through the PMS (S02) waits on the two-squad contract.
 */
export function PmsPlanCard() {
  const titleId = useId()
  const plan = usePmsPlan()
  const leaveFor = useLeaveFor()
  const { checkout, pending, error } = usePmsCheckout({ onRedirect: leaveFor })
  const data = plan.data

  return (
    <section aria-labelledby={titleId} className={cx(cardStyles.base, cardStyles.variants.raised, cardStyles.padding.md, 'flex flex-col gap-3')}>
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 id={titleId} className="m-0 font-display text-lg font-bold tracking-title">
          PMS plan
        </h2>
        {data && <Badge tone={pmsPlanStatusDisplay[data.status].tone}>{pmsPlanStatusDisplay[data.status].label}</Badge>}
      </div>
      <p className="m-0 text-sm text-ink-2">Share your rooms and bookings with the property management system our partner squad runs.</p>
      {!data && plan.status === 'loading' && <Skeleton className="h-16 rounded-card" />}
      {!data && plan.status === 'error' && (
        <div className="flex flex-wrap items-center gap-3">
          <StatusLine tone="error">The plan couldn’t be loaded.</StatusLine>
          <Button size="md" variant="secondary" onClick={plan.refetch}>
            Try again
          </Button>
        </div>
      )}
      {data && (
        <>
          {data.status === 'active' && data.period && (
            <p className="m-0 text-sm">
              Paid from {formatDate(data.period.start)} to <strong>{formatDate(data.period.end)}</strong>.
            </p>
          )}
          {data.status === 'expired' && data.period && <p className="m-0 text-sm">Ended on {formatDate(data.period.end)}.</p>}
          {data.status !== 'active' && (
            <div className="flex flex-col items-start gap-2">
              <Button size="md" loading={pending} loadingText="Opening checkout…" onClick={() => void checkout()}>
                {data.status === 'expired' ? 'Renew' : 'Subscribe'} for {formatMoney(data.price, { display: 'code' })} a year
              </Button>
              <p className="m-0 text-meta text-ink-3">You pay on the payment provider’s page (test mode), then come back here.</p>
            </div>
          )}
          {error && <StatusLine tone="error">The payment page couldn’t be opened. You haven’t been charged. Try again in a minute.</StatusLine>}
        </>
      )}
    </section>
  )
}
