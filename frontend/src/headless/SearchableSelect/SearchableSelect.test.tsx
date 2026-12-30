import { act, render, renderHook, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { useState } from 'react'

import { SearchableSelect, useSearchableSelect, type SearchableOption } from '.'

const countries: SearchableOption<string>[] = [
  { value: 'AU', label: 'Australia', description: '+61', keywords: 'AU' },
  { value: 'KH', label: 'Cambodia', description: '+855', keywords: 'KH' },
  { value: 'VN', label: 'Việt Nam', description: '+84', keywords: 'VN Vietnam' },
]

function Harness({ onChange, error }: { onChange?: (value: string | null) => void; error?: string }) {
  const [value, setValue] = useState<string | null>(null)
  return (
    <SearchableSelect
      label="Country"
      value={value}
      options={countries}
      error={error}
      hint="Where your business is registered."
      onChange={(next) => {
        setValue(next)
        onChange?.(next)
      }}
    />
  )
}

describe('useSearchableSelect', () => {
  it('filters by label, description and keywords, ignoring accents', () => {
    const { result } = renderHook(() => useSearchableSelect(countries))
    act(() => result.current.setQuery('viet'))
    expect(result.current.matches.map((option) => option.value)).toEqual(['VN'])
    act(() => result.current.setQuery('+855'))
    expect(result.current.matches.map((option) => option.value)).toEqual(['KH'])
    act(() => result.current.setQuery('  '))
    expect(result.current.matches).toHaveLength(3)
  })

  it('puts labels that start with the typed text first', () => {
    const cities: SearchableOption<string>[] = [
      { value: 'AU-DRW', label: 'Darwin', description: 'Australia' },
      { value: 'VN-DLI', label: 'Đà Lạt', description: 'Vietnam' },
      { value: 'VN-DAD', label: 'Da Nang', description: 'Vietnam' },
    ]
    const { result } = renderHook(() => useSearchableSelect(cities))
    act(() => result.current.setQuery('da n'))
    expect(result.current.matches.map((option) => option.label)).toEqual(['Da Nang', 'Darwin', 'Đà Lạt'])
    act(() => result.current.setQuery('da l'))
    expect(result.current.matches.map((option) => option.label)).toEqual(['Đà Lạt', 'Darwin'])
    act(() => result.current.setQuery('da'))
    expect(result.current.matches.map((option) => option.label)).toEqual(['Darwin', 'Đà Lạt', 'Da Nang'])
  })

  it('caps the number of matches', () => {
    const { result } = renderHook(() => useSearchableSelect(countries, 2))
    expect(result.current.matches).toHaveLength(2)
  })

  it('maps a value to its label', () => {
    const { result } = renderHook(() => useSearchableSelect(countries))
    expect(result.current.labelOf('KH')).toBe('Cambodia')
    expect(result.current.labelOf(null)).toBe('')
    expect(result.current.labelOf('ZZ')).toBe('')
  })
})

describe('SearchableSelect', () => {
  it('labels and describes the input', () => {
    render(<Harness error="Choose your country." />)
    const input = screen.getByRole('combobox', { name: 'Country' })
    expect(input).toHaveAttribute('aria-invalid', 'true')
    expect(input).toHaveAccessibleDescription('Choose your country. Where your business is registered.')
  })

  it('filters while typing and picks with the keyboard', async () => {
    const onChange = vi.fn()
    render(<Harness onChange={onChange} />)
    const input = screen.getByRole('combobox', { name: 'Country' })
    await userEvent.type(input, 'viet')
    expect(screen.getAllByRole('option')).toHaveLength(1)
    await userEvent.keyboard('{ArrowDown}{Enter}')
    expect(onChange).toHaveBeenCalledWith('VN')
    expect(input).toHaveValue('Việt Nam')
  })

  it('says when nothing matches', async () => {
    render(<Harness />)
    await userEvent.type(screen.getByRole('combobox', { name: 'Country' }), 'zzz')
    expect(screen.getByText('No matches. Check the spelling.')).toBeInTheDocument()
  })

  it('picks by clicking an option', async () => {
    const onChange = vi.fn()
    render(<Harness onChange={onChange} />)
    await userEvent.click(screen.getByRole('button', { name: 'Show country options' }))
    await userEvent.click(screen.getByRole('option', { name: /Cambodia/ }))
    expect(onChange).toHaveBeenCalledWith('KH')
  })
})

it('keeps its label when given a fixed id (for error focus)', () => {
  render(<SearchableSelect label="Country" id="fixed" options={[]} value={null} onChange={() => {}} />)
  expect(screen.getByRole('combobox', { name: 'Country' })).toHaveAttribute('id', 'fixed')
})
