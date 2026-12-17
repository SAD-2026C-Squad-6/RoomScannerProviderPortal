import { useId } from 'react'

import { cx } from '@/utils/cx'
import { formatLongDate } from '@/utils/dates'

import { monthCalendarStyles as s } from './MonthCalendar.styles'
import type { MonthCalendarProps } from './types'
import { useMonthCalendar } from './useMonthCalendar'

function Chevron({ direction }: { direction: 'left' | 'right' }) {
  return (
    <svg viewBox="0 0 16 16" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" className={s.icon} aria-hidden="true">
      <path d={direction === 'left' ? 'M10 4L6 8l4 4' : 'M6 4l4 4-4 4'} />
    </svg>
  )
}

/**
 * Month view with keyboard navigation. Domain-free: what a day means (availability, bookings)
 * comes from `renderDay`, `getDayLabel` and `getDayClassName`.
 */
export function MonthCalendar({ label, renderDay, getDayLabel, getDayClassName, busy, className, ...options }: MonthCalendarProps) {
  const titleId = useId()
  const calendar = useMonthCalendar(options)

  return (
    <div className={cx(s.root, className)}>
      <div className={s.header}>
        <button type="button" className={s.nav} onClick={calendar.prev} disabled={!calendar.canPrev} aria-label="Previous month">
          <Chevron direction="left" />
        </button>
        <h3 id={titleId} className={s.title} aria-live="polite">
          {calendar.label}
        </h3>
        <button type="button" className={s.nav} onClick={calendar.next} disabled={!calendar.canNext} aria-label="Next month">
          <Chevron direction="right" />
        </button>
      </div>

      <table ref={calendar.gridRef} className={s.table} aria-label={`${label}, ${calendar.label}`} aria-busy={busy}>
        <thead>
          <tr>
            {calendar.weekdays.map((name) => (
              <th key={name} scope="col" className={s.weekday} abbr={name}>
                {name.slice(0, 2)}
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {calendar.weeks.map((week) => (
            <tr key={week[0]?.date}>
              {week.map((cell) => {
                if (!cell.inMonth) {
                  return (
                    <td key={cell.date} className={s.cell}>
                      <span className={s.outside} aria-hidden="true" />
                    </td>
                  )
                }
                const state = calendar.dayState(cell.date)
                return (
                  <td key={cell.date} className={s.cell}>
                    <button
                      {...calendar.getDayProps(cell.date)}
                      aria-label={getDayLabel ? getDayLabel(cell.date) : formatLongDate(cell.date)}
                      className={cx(
                        s.day,
                        getDayClassName?.(cell, state) ?? s.dayDefault,
                        state.isToday && s.dayToday,
                        state.isSelected && s.daySelected,
                      )}
                    >
                      <span className={s.dayNumber} aria-hidden="true">
                        {cell.day}
                      </span>
                      {renderDay?.(cell, state)}
                    </button>
                  </td>
                )
              })}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
