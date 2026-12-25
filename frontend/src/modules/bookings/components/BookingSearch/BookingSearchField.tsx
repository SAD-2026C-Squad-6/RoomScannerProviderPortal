import { useState, type FormEvent } from 'react'

import { SearchIcon } from '@/ui'

export interface BookingSearchFieldProps {
  term: string
  onSearch: (term: string) => void
}

/** The design's "Guest or booking number" pill. Searches on Enter, and at once when cleared. */
export function BookingSearchField({ term, onSearch }: BookingSearchFieldProps) {
  const [value, setValue] = useState(term)
  const submit = (event: FormEvent) => {
    event.preventDefault()
    onSearch(value.trim())
  }
  return (
    <form role="search" onSubmit={submit} className="flex h-[42px] items-center gap-2 rounded-full border-[1.5px] border-ink bg-surface px-4 focus-within:outline-2 focus-within:outline-offset-2 focus-within:outline-sage-600">
      <SearchIcon size={16} aria-hidden="true" />
      <input
        type="search"
        value={value}
        onChange={(event) => {
          setValue(event.target.value)
          if (!event.target.value) onSearch('')
        }}
        placeholder="Guest or booking number"
        aria-label="Search bookings"
        className="w-44 min-w-0 border-0 bg-transparent text-sm text-ink focus:outline-none"
      />
    </form>
  )
}
