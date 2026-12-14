import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { useState } from 'react'
import { describe, expect, it, vi } from 'vitest'

import { SearchableSelect } from './SearchableSelect'

interface City {
  id: string
  name: string
}
const cities: City[] = [
  { id: 'hn', name: 'Hanoi' },
  { id: 'hcm', name: 'Ho Chi Minh City' },
  { id: 'mel', name: 'Melbourne' },
]

function Harness({
  onChange = vi.fn(),
  options = cities,
  withButton = false,
}: {
  onChange?: (c: City | null) => void
  options?: City[]
  withButton?: boolean
}) {
  const [value, setValue] = useState<City | null>(null)
  return (
    <SearchableSelect
      label="City"
      options={options}
      value={value}
      onChange={(c) => {
        setValue(c)
        onChange(c)
      }}
      getLabel={(c) => c.name}
      getKey={(c) => c.id}
      renderEmpty={() => 'No cities match.'}
      renderButton={withButton ? () => 'Show cities' : undefined}
    />
  )
}

describe('SearchableSelect', () => {
  it('renders a labelled input', () => {
    render(<Harness />)
    expect(screen.getByRole('combobox', { name: 'City' })).toHaveValue('')
  })

  it('filters options by the typed text, ignoring case', async () => {
    render(<Harness />)

    await userEvent.type(screen.getByRole('combobox', { name: 'City' }), 'h')

    const names = (await screen.findAllByRole('option')).map((o) => o.textContent)
    expect(names).toEqual(['Hanoi', 'Ho Chi Minh City'])
  })

  it('selects with the keyboard and shows the choice in the input', async () => {
    const onChange = vi.fn()
    render(<Harness onChange={onChange} />)
    const input = screen.getByRole('combobox', { name: 'City' })

    await userEvent.type(input, 'mel')
    await screen.findByRole('option', { name: 'Melbourne' })
    await userEvent.keyboard('{ArrowDown}{Enter}')

    expect(onChange).toHaveBeenCalledWith(cities[2])
    expect(input).toHaveValue('Melbourne')
  })

  it('shows the empty template when nothing matches', async () => {
    render(<Harness />)

    await userEvent.type(screen.getByRole('combobox', { name: 'City' }), 'zzz')

    expect(await screen.findByText('No cities match.')).toBeInTheDocument()
    expect(screen.queryAllByRole('option')).toHaveLength(0)
  })

  it('opens and closes from the optional toggle button', async () => {
    render(<Harness withButton />)
    const toggle = screen.getByRole('button', { name: /Show cities/ })

    await userEvent.click(toggle)
    expect(await screen.findAllByRole('option')).toHaveLength(3)

    await userEvent.click(toggle)
    expect(screen.queryAllByRole('option')).toHaveLength(0)
  })

  it('renders no toggle button by default', () => {
    render(<Harness />)
    expect(screen.queryByRole('button')).not.toBeInTheDocument()
  })
})
