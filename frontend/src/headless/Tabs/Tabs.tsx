import { Tab, TabGroup, TabList, TabPanel, TabPanels } from '@headlessui/react'

import { cx } from '@/utils/cx'

import { tabsStyles } from './Tabs.styles'
import type { TabsProps } from './types'
import { useTabs } from './useTabs'

/**
 * Tabs with arrow-key navigation and the tab/tabpanel roles (Headless UI). Each tab can bring its
 * own panel, or all share one (the bookings list, re-filtered per tab).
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
  const segmented = variant === 'segmented'

  return (
    <TabGroup selectedIndex={selectedIndex} onChange={select} className={className}>
      <TabList aria-label={label} className={segmented ? tabsStyles.segmentedList : tabsStyles.underlineList}>
        {tabs.map((tab) => (
          <Tab key={tab.key} disabled={tab.disabled} className={segmented ? tabsStyles.segmentedTab : tabsStyles.underlineTab}>
            {tab.label}
            {tab.count !== undefined && <span className={tabsStyles.count}>{tab.count}</span>}
          </Tab>
        ))}
      </TabList>
      {(children !== undefined || tabs.some((tab) => tab.panel !== undefined)) && (
        <TabPanels>
          {tabs.map((tab) => (
            <TabPanel key={tab.key} className={cx(tabsStyles.panel, panelClassName)}>
              {tab.panel ?? children}
            </TabPanel>
          ))}
        </TabPanels>
      )}
    </TabGroup>
  )
}
