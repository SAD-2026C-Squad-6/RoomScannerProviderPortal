import { Link } from 'react-router-dom'

import { paths } from '@/config/routes'
import { buttonStyles, cardStyles, Spinner } from '@/ui'
import { cx } from '@/utils/cx'
import { formatDate } from '@/utils/dates'

import { usePmsActivation, type UsePmsActivationOptions } from '../../hooks'

export type PmsReturnPanelProps = UsePmsActivationOptions

/** Back from the payment page: wait for Account to confirm the plan, or say it was cancelled (PP-PMS-S01). */
export function PmsReturnPanel(props: PmsReturnPanelProps) {
  const { phase, plan } = usePmsActivation(props)
  const back = (
    <Link to={paths.profile} className={buttonStyles({ variant: phase === 'active' ? 'primary' : 'secondary', size: 'md' })}>
      Back to Your business
    </Link>
  )

  return (
    <section aria-live="polite" className={cx(cardStyles.base, cardStyles.variants.raised, cardStyles.padding.lg, 'mx-auto flex w-full max-w-xl flex-col items-start gap-4')}>
      {phase === 'confirming' && (
        <>
          <Spinner size={28} />
          <h1 className="m-0 font-display text-2xl font-bold tracking-title">Confirming your payment…</h1>
          <p role="status" className="m-0 text-ink-2">
            The plan turns on as soon as the payment provider tells us it went through. This usually takes a few seconds.
          </p>
        </>
      )}
      {phase === 'active' && (
        <>
          <h1 className="m-0 font-display text-2xl font-bold tracking-title">Your PMS plan is active.</h1>
          <p className="m-0 text-ink-2">{plan?.period ? `It runs until ${formatDate(plan.period.end)}.` : 'It runs for a year.'} You’ll see it on Your business.</p>
          {back}
        </>
      )}
      {phase === 'slow' && (
        <>
          <h1 className="m-0 font-display text-2xl font-bold tracking-title">Still confirming your payment.</h1>
          <p className="m-0 text-ink-2">This is taking longer than usual. You won’t be charged twice: Your business shows the plan once it’s confirmed.</p>
          {back}
        </>
      )}
      {phase === 'cancelled' && (
        <>
          <h1 className="m-0 font-display text-2xl font-bold tracking-title">Checkout was cancelled.</h1>
          <p className="m-0 text-ink-2">You haven’t been charged. You can subscribe any time from Your business.</p>
          {back}
        </>
      )}
    </section>
  )
}
