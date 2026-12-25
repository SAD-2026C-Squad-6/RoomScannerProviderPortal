import { cx } from '@/utils/cx'

import { useTabList } from '../primitives'
import { tabsStyles } from './Tabs.styles'
import type { TabsProps } from './types'
import { useTabs } from './useTabs'

/**
 * Tabs with arrow-key navigation and the tab/tabpanel roles (tabs pattern, see
 * primitives/useTabList). Each tab can bring its own panel, or all share one (the bookings list,
 * re-filtered per tab).
 */
export function Tabs<K extends string>({
  tabs,
  label,
  selectedKey,
  defaultKey,
  onChange,
  variant = 'segmented',
  children,
  className,
  panelClassName,
}: TabsProps<K>) {
  const { selectedIndex, select } = useTabs({ keys: tabs.map((tab) => tab.key), selectedKey, defaultKey, onChange })
  const { listProps, tabProps, panelProps } = useTabList({ tabs, selectedIndex, onSelect: select })
  const segmented = variant === 'segmented'
  const hasPanels = children !== undefined || tabs.some((tab) => tab.panel !== undefined)

  return (
    <div className={className}>
      <div {...listProps} aria-label={label} className={segmented ? tabsStyles.segmentedList : tabsStyles.underlineList}>
        {tabs.map((tab, index) => (
          <button key={tab.key} {...tabProps(index, hasPanels)} className={segmented ? tabsStyles.segmentedTab : tabsStyles.underlineTab}>
            {tab.label}
            {tab.count !== undefined && <span className={tabsStyles.count}>{tab.count}</span>}
          </button>
        ))}
      </div>
      {hasPanels &&
        tabs.map((tab, index) => (
          <div key={tab.key} {...panelProps(index)} className={cx(tabsStyles.panel, panelClassName)}>
            {index === selectedIndex ? (tab.panel ?? children) : null}
          </div>
        ))}
    </div>
  )
}
