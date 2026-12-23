import { LoginForm } from '@/modules/auth'
import { cx } from '@/utils/cx'

/** A week of nights at a glance: the design's tile strip under the headline (decorative). */
const tiles = ['ink', 'ink', 'free', 'new', 'ink', 'free', 'ink'] as const
const tileStyles = {
  ink: 'bg-ink',
  free: 'bg-sunken shadow-[inset_0_0_0_1.5px_var(--color-line-soft)]',
  new: 'bg-sage-50 shadow-[inset_0_0_0_1.5px_var(--color-sage-600)]',
}

export default function LoginPage() {
  return (
    <div className="flex flex-1 flex-wrap items-center gap-12">
      <div className="flex min-w-0 flex-[999_1_460px] flex-col gap-7">
        <h1 className="m-0 max-w-[10ch] font-display text-[clamp(44px,6.4vw,84px)] leading-[0.95] font-extrabold tracking-[-0.045em]">
          Every room, every night, in one place.
        </h1>
        <div aria-hidden="true" className="grid grid-cols-[repeat(7,44px)] gap-1.5">
          {tiles.map((tile, index) => (
            <span key={index} className={cx('h-11 rounded-[10px]', tileStyles[tile])} />
          ))}
        </div>
        <p className="m-0 max-w-[44ch] text-[17px] leading-normal text-ink-2">Built for homestays and small hotels.</p>
      </div>
      <div className="flex max-w-[440px] min-w-0 flex-[1_1_380px] flex-col gap-4">
        <LoginForm />
      </div>
    </div>
  )
}
