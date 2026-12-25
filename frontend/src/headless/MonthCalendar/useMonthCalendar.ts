import { useCallback, useEffect, useMemo, useRef, useState, type KeyboardEvent } from 'react'

import { addDays, addMonths, formatMonth, isoToday, monthGrid, shiftMonth, startOfMonth, weekdayIndex, weekdayNames, type IsoDate } from '@/utils/dates'

export interface UseMonthCalendarOptions {
  month: IsoDate
  onMonthChange: (month: IsoDate) => void
  minMonth?: IsoDate
  maxMonth?: IsoDate
  today?: IsoDate
  selectedDate?: IsoDate | null
  onSelectDate?: (date: IsoDate) => void
  isDateDisabled?: (date: IsoDate) => boolean
}

const keyMoves: Record<string, (date: IsoDate) => IsoDate> = {
  ArrowLeft: (d) => addDays(d, -1),
  ArrowRight: (d) => addDays(d, 1),
  ArrowUp: (d) => addDays(d, -7),
  ArrowDown: (d) => addDays(d, 7),
  Home: (d) => addDays(d, -weekdayIndex(d)),
  End: (d) => addDays(d, 6 - weekdayIndex(d)),
  PageUp: (d) => shiftMonth(d, -1),
  PageDown: (d) => shiftMonth(d, 1),
}

/**
 * Month grid behaviour: navigation limited to [minMonth, maxMonth], a roving tab stop on the
 * days with arrow / Home / End / PageUp / PageDown keys, and selection.
 */
export function useMonthCalendar({
  month,
  onMonthChange,
  minMonth,
  maxMonth,
  today: todayOption,
  selectedDate = null,
  onSelectDate,
  isDateDisabled,
}: UseMonthCalendarOptions) {
  const first = startOfMonth(month)
  const today = todayOption ?? isoToday()
  const min = minMonth ? startOfMonth(minMonth) : null
  const max = maxMonth ? startOfMonth(maxMonth) : null
  const canPrev = min === null || addMonths(first, -1) >= min
  const canNext = max === null || addMonths(first, 1) <= max

  const weeks = useMemo(() => monthGrid(first), [first])
  const weekdays = useMemo(() => weekdayNames(), [])

  const inMonth = (date: IsoDate | null): date is IsoDate => date !== null && startOfMonth(date) === first
  const defaultFocus = inMonth(selectedDate) ? selectedDate : inMonth(today) ? today : first
  const [focused, setFocused] = useState<IsoDate>(defaultFocus)
  const focusedDate = inMonth(focused) ? focused : defaultFocus

  const gridRef = useRef<HTMLTableElement>(null)
  const moveFocus = useRef(false)
  useEffect(() => {
    if (!moveFocus.current) return
    moveFocus.current = false
    gridRef.current?.querySelector<HTMLButtonElement>(`[data-date="${focusedDate}"]`)?.focus()
  }, [focusedDate])

  const goToMonth = useCallback(
    (target: IsoDate) => {
      const next = startOfMonth(target)
      if ((min !== null && next < min) || (max !== null && next > max)) return false
      onMonthChange(next)
      return true
    },
    [max, min, onMonthChange],
  )

  const onKeyDown = (event: KeyboardEvent) => {
    const move = keyMoves[event.key]
    if (!move) return
    event.preventDefault()
    const target = move(focusedDate)
    if (!inMonth(target) && !goToMonth(target)) return
    moveFocus.current = true
    setFocused(target)
  }

  const isDisabled = (date: IsoDate) => isDateDisabled?.(date) ?? false

  return {
    gridRef,
    label: formatMonth(first),
    weeks,
    weekdays,
    canPrev,
    canNext,
    prev: () => goToMonth(addMonths(first, -1)),
    next: () => goToMonth(addMonths(first, 1)),
    focusedDate,
    dayState: (date: IsoDate) => ({ isToday: date === today, isSelected: date === selectedDate, isDisabled: isDisabled(date) }),
    getDayProps: (date: IsoDate) => ({
      type: 'button' as const,
      'data-date': date,
      tabIndex: date === focusedDate ? 0 : -1,
      'aria-pressed': onSelectDate ? date === selectedDate : undefined,
      'aria-current': date === today ? ('date' as const) : undefined,
      disabled: isDisabled(date),
      onKeyDown,
      onFocus: () => setFocused(date),
      onClick: () => {
        setFocused(date)
        onSelectDate?.(date)
      },
    }),
  }
}
