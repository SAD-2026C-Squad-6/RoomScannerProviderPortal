import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { useState } from 'react'

import type { IsoDate } from '@/utils/dates'

import { MonthCalendar } from './MonthCalendar'
import type { MonthCalendarProps } from './types'

function Harness(props: Partial<MonthCalendarProps> & { initialMonth?: IsoDate; onSelect?: (date: IsoDate) => void }) {
  const { initialMonth = '2027-04-01', onSelect, ...rest } = props
  const [month, setMonth] = useState(initialMonth)
  const [selected, setSelected] = useState<IsoDate | null>(null)
  return (
    <MonthCalendar
      label="Availability"
      month={month}
      onMonthChange={setMonth}
      today="2027-04-12"
      selectedDate={selected}
      onSelectDate={(date) => {
        setSelected(date)
        onSelect?.(date)
      }}
      {...rest}
    />
  )
}

const day = (name: RegExp | string) => screen.getByRole('button', { name })

describe('MonthCalendar', () => {
  it('renders the month with Monday-first weekdays and only this month’s days', () => {
    render(<Harness />)
    expect(screen.getByRole('heading', { name: 'April 2027' })).toBeInTheDocument()
    const table = screen.getByRole('table', { name: 'Availability, April 2027' })
    expect(within(table).getAllByRole('columnheader').map((th) => th.textContent)).toEqual(['Mo', 'Tu', 'We', 'Th', 'Fr', 'Sa', 'Su'])
    expect(within(table).getAllByRole('button')).toHaveLength(30)
    expect(day('Monday 12 April 2027')).toHaveAttribute('aria-current', 'date')
  })

  it('moves between months with the arrow buttons within the limits', async () => {
    const user = userEvent.setup()
    render(<Harness minMonth="2027-04-01" maxMonth="2027-05-20" />)

    expect(screen.getByRole('button', { name: 'Previous month' })).toBeDisabled()
    await user.click(screen.getByRole('button', { name: 'Next month' }))
    expect(screen.getByRole('heading', { name: 'May 2027' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Next month' })).toBeDisabled()
  })

  it('selects a day by click', async () => {
    const user = userEvent.setup()
    const onSelect = vi.fn()
    render(<Harness onSelect={onSelect} />)
    await user.click(day('Wednesday 14 April 2027'))
    expect(onSelect).toHaveBeenCalledWith('2027-04-14')
    expect(day('Wednesday 14 April 2027')).toHaveAttribute('aria-pressed', 'true')
  })

  it('has one tab stop (today) and moves focus with the arrow keys, crossing months', async () => {
    const user = userEvent.setup()
    render(<Harness />)
    const todayButton = day('Monday 12 April 2027')
    expect(todayButton).toHaveAttribute('tabindex', '0')
    expect(day('Tuesday 13 April 2027')).toHaveAttribute('tabindex', '-1')

    todayButton.focus()
    await user.keyboard('{ArrowRight}')
    expect(day('Tuesday 13 April 2027')).toHaveFocus()
    await user.keyboard('{ArrowDown}')
    expect(day('Tuesday 20 April 2027')).toHaveFocus()
    await user.keyboard('{Home}')
    expect(day('Monday 19 April 2027')).toHaveFocus()
    await user.keyboard('{End}')
    expect(day('Sunday 25 April 2027')).toHaveFocus()

    await user.keyboard('{ArrowDown}{ArrowDown}')
    expect(screen.getByRole('heading', { name: 'May 2027' })).toBeInTheDocument()
    expect(day('Sunday 9 May 2027')).toHaveFocus()

    await user.keyboard('{PageUp}')
    expect(screen.getByRole('heading', { name: 'April 2027' })).toBeInTheDocument()
    expect(day('Friday 9 April 2027')).toHaveFocus()

    await user.keyboard('{Enter}')
    expect(day('Friday 9 April 2027')).toHaveAttribute('aria-pressed', 'true')
  })

  it('does not move focus past the earliest month', async () => {
    const user = userEvent.setup()
    render(<Harness minMonth="2027-04-01" />)
    day('Monday 12 April 2027').focus()
    await user.keyboard('{PageUp}')
    expect(screen.getByRole('heading', { name: 'April 2027' })).toBeInTheDocument()
    expect(day('Monday 12 April 2027')).toHaveFocus()
  })

  it('renders day content, labels and disabled days from the consumer', () => {
    render(
      <Harness
        getDayLabel={(date) => `${date}: label`}
        renderDay={(cell) => (cell.day === 1 ? <span>3 left</span> : null)}
        isDateDisabled={(date) => date < '2027-04-12'}
        getDayClassName={(cell) => (cell.day === 2 ? 'tone-x' : undefined)}
      />,
    )
    expect(day('2027-04-01: label')).toHaveTextContent('3 left')
    expect(day('2027-04-01: label')).toBeDisabled()
    expect(day('2027-04-12: label')).toBeEnabled()
    expect(day('2027-04-02: label')).toHaveClass('tone-x')
  })

  it('marks the grid busy while its data loads', () => {
    render(<Harness busy />)
    expect(screen.getByRole('table')).toHaveAttribute('aria-busy', 'true')
  })
})
