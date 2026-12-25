import { render, renderHook, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { useState } from 'react'

import { Select, useSelect, type SelectOption } from '.'

const branches: SelectOption<string | null>[] = [
  { value: null, label: 'All branches', description: '6 rooms' },
  { value: 'b1', label: 'Sunrise Da Lat', description: '4 rooms' },
  { value: 'b2', label: 'Sunrise Hoi An', description: '1 room' },
  { value: 'b3', label: 'Closed branch', disabled: true },
]

function PillHarness({ onChange }: { onChange?: (value: string | null) => void }) {
  const [value, setValue] = useState<string | null>(null)
  return (
    <Select
      variant="pill"
      label="Branch"
      value={value}
      options={branches}
      onChange={(next) => {
        setValue(next)
        onChange?.(next)
      }}
    />
  )
}

describe('useSelect', () => {
  it('finds the selected option and its label', () => {
    const { result } = renderHook(() => useSelect(branches, 'b2'))
    expect(result.current.selectedLabel).toBe('Sunrise Hoi An')
  })

  it('returns null when nothing matches', () => {
    const { result } = renderHook(() => useSelect(branches, 'missing'))
    expect(result.current).toEqual({ selected: null, selectedLabel: null })
  })

  it('accepts a custom equality', () => {
    const options = [{ value: { id: 'a' }, label: 'A' }]
    const { result } = renderHook(() => useSelect(options, { id: 'a' }, (x, y) => x.id === y.id))
    expect(result.current.selectedLabel).toBe('A')
  })
})

describe('Select (pill)', () => {
  it('shows the label and current value in one button', () => {
    render(<PillHarness />)
    expect(screen.getByRole('button', { name: /Branch\s*All branches/ })).toBeInTheDocument()
  })

  it('opens the options with descriptions and picks one by mouse', async () => {
    const onChange = vi.fn()
    render(<PillHarness onChange={onChange} />)
    await userEvent.click(screen.getByRole('button', { name: /Branch/ }))
    const option = screen.getByRole('option', { name: /Sunrise Da Lat/ })
    expect(option).toHaveTextContent('4 rooms')
    await userEvent.click(option)
    expect(onChange).toHaveBeenCalledWith('b1')
    expect(screen.getByRole('button', { name: /Sunrise Da Lat/ })).toBeInTheDocument()
  })

  it('picks with the keyboard and skips disabled options', async () => {
    const onChange = vi.fn()
    render(<PillHarness onChange={onChange} />)
    screen.getByRole('button', { name: /Branch/ }).focus()
    await userEvent.keyboard('{ArrowDown}')
    expect(screen.getByRole('option', { name: 'Closed branch' })).toHaveAttribute('aria-disabled', 'true')
    await userEvent.keyboard('{End}{Enter}')
    expect(onChange).toHaveBeenCalledWith('b2')
  })
})

describe('Select (field)', () => {
  it('labels the control and shows a placeholder until chosen', async () => {
    const onChange = vi.fn()
    render(<Select label="Room type" value={'' as string} onChange={onChange} placeholder="Pick a type" options={[{ value: 'DOUBLE', label: 'Double bed' }]} />)
    const button = screen.getByRole('button', { name: /Room type/ })
    expect(button).toHaveTextContent('Pick a type')
    await userEvent.click(button)
    await userEvent.click(screen.getByRole('option', { name: 'Double bed' }))
    expect(onChange).toHaveBeenCalledWith('DOUBLE')
  })

  it('renders options with a page template', async () => {
    render(
      <Select
        label="Package"
        value="none"
        onChange={() => {}}
        options={[{ value: 'none', label: 'No discount' }]}
        renderOption={(option, state) => <span>{`${option.label}${state.selected ? ' (current)' : ''}`}</span>}
      />,
    )
    await userEvent.click(screen.getByRole('button', { name: /Package/ }))
    expect(screen.getByRole('option')).toHaveTextContent('No discount (current)')
  })
})
