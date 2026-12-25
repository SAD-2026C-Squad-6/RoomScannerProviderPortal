import { act, render, renderHook, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { useState } from 'react'

import { Tabs, useTabs, type TabItem } from '.'

type Filter = 'all' | 'waiting' | 'upcoming'
const tabs: TabItem<Filter>[] = [
  { key: 'all', label: 'All', count: 9 },
  { key: 'waiting', label: 'Waiting', count: 4 },
  { key: 'upcoming', label: 'Upcoming', count: 3 },
]

describe('useTabs', () => {
  const keys = ['a', 'b', 'c'] as const

  it('starts on the default key when uncontrolled', () => {
    const { result } = renderHook(() => useTabs({ keys, defaultKey: 'b' }))
    expect(result.current).toMatchObject({ selectedIndex: 1, selectedKey: 'b' })
    act(() => result.current.select(2))
    expect(result.current.selectedKey).toBe('c')
  })

  it('follows selectedKey when controlled and reports changes', () => {
    const onChange = vi.fn()
    const { result } = renderHook(() => useTabs({ keys, selectedKey: 'c', onChange }))
    expect(result.current.selectedIndex).toBe(2)
    act(() => result.current.select(0))
    expect(onChange).toHaveBeenCalledWith('a')
    expect(result.current.selectedKey).toBe('c')
  })

  it('falls back to the first tab for an unknown key and ignores bad indexes', () => {
    const onChange = vi.fn()
    const { result } = renderHook(() => useTabs({ keys, selectedKey: 'z' as 'a', onChange }))
    expect(result.current.selectedIndex).toBe(0)
    act(() => result.current.select(9))
    expect(onChange).not.toHaveBeenCalled()
  })
})

function Controlled() {
  const [filter, setFilter] = useState<Filter>('waiting')
  return (
    <Tabs label="Show" tabs={tabs} selectedKey={filter} onChange={setFilter}>
      <p>Showing {filter}</p>
    </Tabs>
  )
}

describe('Tabs', () => {
  it('renders named tabs with counts and the shared panel', () => {
    render(<Controlled />)
    expect(screen.getByRole('tablist', { name: 'Show' })).toBeInTheDocument()
    expect(screen.getByRole('tab', { name: 'Waiting 4', selected: true })).toBeInTheDocument()
    expect(screen.getByRole('tabpanel')).toHaveTextContent('Showing waiting')
  })

  it('switches by click and by arrow keys', async () => {
    render(<Controlled />)
    await userEvent.click(screen.getByRole('tab', { name: 'All 9' }))
    expect(screen.getByRole('tabpanel')).toHaveTextContent('Showing all')

    await userEvent.keyboard('{ArrowRight}')
    expect(screen.getByRole('tab', { name: 'Waiting 4' })).toHaveFocus()
    expect(screen.getByRole('tabpanel')).toHaveTextContent('Showing waiting')
  })

  it('renders per-tab panels', async () => {
    render(
      <Tabs
        label="Rating topics"
        variant="underline"
        tabs={[
          { key: 'service', label: 'Service', panel: <p>Service stats</p> },
          { key: 'room', label: 'Room', panel: <p>Room stats</p> },
        ]}
      />,
    )
    expect(screen.getByRole('tabpanel')).toHaveTextContent('Service stats')
    await userEvent.click(screen.getByRole('tab', { name: 'Room' }))
    expect(screen.getByRole('tabpanel')).toHaveTextContent('Room stats')
  })

  it('renders only the tab list when there is no panel content', () => {
    render(<Tabs label="Show" tabs={tabs} />)
    expect(screen.queryByRole('tabpanel')).not.toBeInTheDocument()
  })
})
