import { useCallback, useState } from 'react'

import type { UseTabsOptions } from './types'

/**
 * Selection for a tab set, controlled (selectedKey + onChange, e.g. from the URL) or uncontrolled
 * (defaultKey). Works with keys so callers never deal with indexes.
 */
export function useTabs<K extends string>({ keys, selectedKey, defaultKey, onChange }: UseTabsOptions<K>) {
  const [internalKey, setInternalKey] = useState<K | undefined>(defaultKey ?? keys[0])
  const activeKey = selectedKey ?? internalKey
  const found = activeKey === undefined ? -1 : keys.indexOf(activeKey)
  const selectedIndex = found === -1 ? 0 : found

  const select = useCallback(
    (index: number) => {
      const key = keys[index]
      if (key === undefined) return
      if (selectedKey === undefined) setInternalKey(key)
      onChange?.(key)
    },
    [keys, selectedKey, onChange],
  )

  return { selectedIndex, selectedKey: keys[selectedIndex], select }
}
