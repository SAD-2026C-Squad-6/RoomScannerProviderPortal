import type { ReactNode, SVGProps } from 'react'

export type IconProps = Omit<SVGProps<SVGSVGElement>, 'children'> & { size?: number }

/** Stroke icons in the design's 24px grid. Decorative: hidden from screen readers. */
function make(paths: ReactNode, displayName: string) {
  function Icon({ size = 16, strokeWidth = 2.2, ...rest }: IconProps) {
    return (
      <svg
        width={size}
        height={size}
        viewBox="0 0 24 24"
        fill="none"
        stroke="currentColor"
        strokeWidth={strokeWidth}
        strokeLinecap="round"
        strokeLinejoin="round"
        aria-hidden="true"
        focusable="false"
        {...rest}
      >
        {paths}
      </svg>
    )
  }
  Icon.displayName = displayName
  return Icon
}

export const CheckIcon = make(<path d="M5 12.5l4.5 4.5L19 7.5" />, 'CheckIcon')
export const CloseIcon = make(<path d="M6 6l12 12M18 6L6 18" />, 'CloseIcon')
export const PlusIcon = make(<path d="M12 5v14M5 12h14" />, 'PlusIcon')
export const ChevronDownIcon = make(<path d="M6 9l6 6 6-6" />, 'ChevronDownIcon')
export const ChevronLeftIcon = make(<path d="M15 6l-6 6 6 6" />, 'ChevronLeftIcon')
export const ChevronRightIcon = make(<path d="M9 6l6 6-6 6" />, 'ChevronRightIcon')
export const ArrowUpIcon = make(<path d="M12 19V5M6 11l6-6 6 6" />, 'ArrowUpIcon')
export const ArrowDownIcon = make(<path d="M12 5v14M6 13l6 6 6-6" />, 'ArrowDownIcon')
export const SearchIcon = make(
  <>
    <circle cx="11" cy="11" r="6.5" />
    <path d="M16 16l4 4" />
  </>,
  'SearchIcon',
)
export const AlertIcon = make(
  <>
    <circle cx="12" cy="12" r="9" />
    <path d="M12 7.5v5.5M12 16.5v.01" />
  </>,
  'AlertIcon',
)
export const CopyIcon = make(
  <>
    <rect x="9" y="9" width="11" height="11" rx="2" />
    <path d="M5 15V6a2 2 0 0 1 2-2h8" />
  </>,
  'CopyIcon',
)
export const StarIcon = make(<path d="M12 3.5l2.6 5.3 5.9.9-4.3 4.1 1 5.8-5.2-2.7-5.2 2.7 1-5.8-4.3-4.1 5.9-.9z" />, 'StarIcon')
export const HomeIcon = make(<path d="M4 11l8-6.5 8 6.5V20h-5.5v-5h-5v5H4z" />, 'HomeIcon')
export const CalendarIcon = make(
  <>
    <rect x="4" y="5" width="16" height="15" rx="2.5" />
    <path d="M4 10h16M9 3v4M15 3v4" />
  </>,
  'CalendarIcon',
)
export const BedIcon = make(<path d="M3 18V7M3 13h18v5M21 13v-1.5A3.5 3.5 0 0 0 17.5 8H11v5M7 11.5h.01" />, 'BedIcon')
export const TagIcon = make(
  <>
    <path d="M3.5 12.5V4h8.5l8.5 8.5-8.5 8.5z" />
    <circle cx="8" cy="8.5" r="1.3" />
  </>,
  'TagIcon',
)
export const UserIcon = make(
  <>
    <circle cx="12" cy="8.5" r="4" />
    <path d="M4.5 20.5c1.2-3.8 4-5.5 7.5-5.5s6.3 1.7 7.5 5.5" />
  </>,
  'UserIcon',
)
export const MoreIcon = make(
  <>
    <circle cx="5" cy="12" r="1.2" />
    <circle cx="12" cy="12" r="1.2" />
    <circle cx="19" cy="12" r="1.2" />
  </>,
  'MoreIcon',
)
export const ImageIcon = make(
  <>
    <rect x="3.5" y="5" width="17" height="14" rx="2.5" />
    <circle cx="9" cy="10" r="1.6" />
    <path d="M20.5 16l-5-4.5-8 7.5" />
  </>,
  'ImageIcon',
)
