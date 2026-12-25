const base =
  'inline-flex h-10 cursor-pointer items-center justify-center rounded-full px-4 text-meta font-semibold disabled:cursor-not-allowed disabled:opacity-50'

/** Button classes by variant, for headless components that take class names instead of a component. */
export const actionButtonClasses = {
  /** White pill with an ink outline: everyday and safe actions. */
  outline: `${base} border-[1.5px] border-ink bg-surface text-ink hover:bg-hover`,
  /** Solid red: the destructive action in a confirm. */
  danger: `${base} bg-danger text-surface`,
  /** Solid ink: the main action of a form (Save changes). */
  solid: `${base} bg-ink text-surface hover:bg-sage-600`,
  /** Outline pill that stays dark while pressed (`aria-pressed`): amenity and filter toggles. */
  toggle: `${base} border-[1.5px] border-ink bg-surface font-medium text-ink hover:bg-hover aria-pressed:bg-ink aria-pressed:text-surface`,
  /** Small outline pill for actions on a photo or card (Remove, Earlier, Later). */
  chip: 'inline-flex h-7 cursor-pointer items-center rounded-full border-[1.5px] border-ink bg-surface px-2.5 text-xs font-semibold text-ink hover:bg-hover disabled:cursor-not-allowed disabled:opacity-50',
} as const

export type ActionButtonVariant = keyof typeof actionButtonClasses
