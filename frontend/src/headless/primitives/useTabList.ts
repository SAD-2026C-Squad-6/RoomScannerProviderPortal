import { useId, useRef, type KeyboardEvent } from 'react'

import { firstEnabled, lastEnabled, stepEnabled } from './listNavigation'

export interface UseTabListOptions {
  tabs: readonly { disabled?: boolean }[]
  selectedIndex: number
  onSelect: (index: number) => void
}

/**
 * Tabs with automatic activation (WAI-ARIA tabs pattern): one Tab stop on the selected tab; Left
 * and Right (wrapping) and Home/End move focus and select at once, skipping disabled tabs.
 */
export function useTabList({ tabs, selectedIndex, onSelect }: UseTabListOptions) {
  const baseId = useId()
  const tabId = (index: number) => `${baseId}tab-${index}`
  const panelId = (index: number) => `${baseId}panel-${index}`
  const refs = useRef<(HTMLButtonElement | null)[]>([])

  const move = (index: number) => {
    if (index < 0) return
    refs.current[index]?.focus()
    onSelect(index)
  }

  const listProps = {
    role: 'tablist' as const,
    'aria-orientation': 'horizontal' as const,
    onKeyDown: (event: KeyboardEvent) => {
      const current = refs.current.findIndex((element) => element === document.activeElement)
      const from = current === -1 ? selectedIndex : current
      if (event.key === 'ArrowRight') move(stepEnabled(tabs, from, 1, true))
      else if (event.key === 'ArrowLeft') move(stepEnabled(tabs, from, -1, true))
      else if (event.key === 'Home') move(firstEnabled(tabs))
      else if (event.key === 'End') move(lastEnabled(tabs))
      else return
      event.preventDefault()
    },
  }

  const tabProps = (index: number, hasPanels: boolean) => {
    const selected = index === selectedIndex
    const disabled = Boolean(tabs[index]?.disabled)
    return {
      ref: (element: HTMLButtonElement | null) => {
        refs.current[index] = element
      },
      id: tabId(index),
      type: 'button' as const,
      role: 'tab' as const,
      'aria-selected': selected,
      'aria-controls': hasPanels ? panelId(index) : undefined,
      tabIndex: selected ? 0 : -1,
      disabled,
      'data-selected': selected ? '' : undefined,
      'data-disabled': disabled ? '' : undefined,
      onClick: () => onSelect(index),
    }
  }

  const panelProps = (index: number) => ({
    id: panelId(index),
    role: 'tabpanel' as const,
    'aria-labelledby': tabId(index),
    tabIndex: index === selectedIndex ? 0 : -1,
    hidden: index !== selectedIndex,
  })

  return { listProps, tabProps, panelProps }
}
