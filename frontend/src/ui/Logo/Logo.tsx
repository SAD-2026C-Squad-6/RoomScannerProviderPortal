import { cx } from '@/utils/cx'

import { logoStyles } from './Logo.styles'
import type { LogoProps } from './types'

/** The RoomScanner mark from the design, with its wordmark. */
export function Logo({ wordmark = 'RoomScanner', compact = false, size = 36, className }: LogoProps) {
  return (
    <span className={cx(logoStyles.root, className)}>
      <svg width={size} height={size} viewBox="178 178 894 894" aria-hidden="true" focusable="false">
        <rect x="178" y="178" width="894" height="894" rx="230" fill="#121212" />
        <rect x="438" y="413" width="90" height="467" rx="30" fill="#fff" />
        <polyline points="398,652 672,415 826,548" fill="none" stroke="#fff" strokeWidth="82" strokeLinecap="round" strokeLinejoin="round" />
        <text x="701" y="880" textAnchor="middle" fontFamily="Nunito, sans-serif" fontWeight="900" fontSize="610" fill="#78B6A3">
          s
        </text>
      </svg>
      <span className={cx(logoStyles.wordmark, compact && logoStyles.compact)}>{wordmark}</span>
    </span>
  )
}
