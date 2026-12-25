import type { ReactNode } from 'react'

export interface TabItem<K extends string> {
  key: K
  label: ReactNode
  /** Shown after the label, e.g. "Waiting 4". */
  count?: number
  /** Content of this tab. Tabs without one show the shared children (one list, filtered). */
  panel?: ReactNode
  disabled?: boolean
}

export interface UseTabsOptions<K extends string> {
  keys: readonly K[]
  /** Controlled selection, e.g. kept in the URL. */
  selectedKey?: K
  /** Initial selection when uncontrolled. Defaults to the first tab. */
  defaultKey?: K
  onChange?: (key: K) => void
}

export interface TabsProps<K extends string> extends Omit<UseTabsOptions<K>, 'keys'> {
  tabs: readonly TabItem<K>[]
  /** Accessible name of the tab list, e.g. "Show". */
  label: string
  /** segmented: the design's pill group. underline: text tabs over a rule (inside cards). */
  variant?: 'segmented' | 'underline'
  /** Shared panel content for tabs that have no panel of their own. */
  children?: ReactNode
  className?: string
  panelClassName?: string
}
