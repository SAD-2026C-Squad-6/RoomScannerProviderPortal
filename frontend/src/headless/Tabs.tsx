import { Tab, TabGroup, TabList, TabPanel, TabPanels } from '@headlessui/react'
import type { ReactNode } from 'react'

export interface TabItem {
  key: string
  label: ReactNode
  panel: ReactNode
}

export interface TabsProps {
  tabs: readonly TabItem[]
  /** Controlled: the key of the selected tab. */
  selected: string
  onChange: (key: string) => void
  /** Accessible name of the tab list. */
  label: string
  /** Up and down arrows move between tabs, for a list of tabs stacked vertically. */
  vertical?: boolean
  classNames?: { list?: string; tab?: string; panels?: string; panel?: string }
}

/** Selected tab, arrow-key navigation and the active panel (Headless UI). Pages supply labels, panels and classes. */
export function Tabs({ tabs, selected, onChange, label, vertical, classNames = {} }: TabsProps) {
  const index = Math.max(0, tabs.findIndex((t) => t.key === selected))
  return (
    <TabGroup vertical={vertical} selectedIndex={index} onChange={(i) => onChange(tabs[i]?.key ?? selected)}>
      <TabList aria-label={label} className={classNames.list}>
        {tabs.map((t) => (
          <Tab key={t.key} className={classNames.tab}>
            {t.label}
          </Tab>
        ))}
      </TabList>
      <TabPanels className={classNames.panels}>
        {tabs.map((t) => (
          <TabPanel key={t.key} className={classNames.panel}>
            {t.panel}
          </TabPanel>
        ))}
      </TabPanels>
    </TabGroup>
  )
}
