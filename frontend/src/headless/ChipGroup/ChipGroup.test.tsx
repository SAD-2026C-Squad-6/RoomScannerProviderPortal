import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { useState } from 'react'

import { ChipGroup } from './ChipGroup'

const options = [
  { value: 'FREE_WIFI', label: 'Free Wi-Fi' },
  { value: 'KITCHEN', label: 'Kitchen' },
  { value: 'PETS_ALLOWED', label: 'Pets allowed' },
]

function Controlled({ initial = [] as string[], onChange = vi.fn(), disabled = false }) {
  const [value, setValue] = useState(initial)
  return (
    <ChipGroup
      label="Amenities"
      options={options}
      value={value}
      disabled={disabled}
      hint="Pick all that apply."
      onChange={(next) => {
        onChange(next)
        setValue(next)
      }}
    />
  )
}

describe('ChipGroup', () => {
  it('renders a labelled group of toggle buttons with the selection pressed', () => {
    render(<Controlled initial={['KITCHEN']} />)
    const group = screen.getByRole('group', { name: 'Amenities' })
    expect(group).toHaveAccessibleDescription('Pick all that apply.')
    expect(screen.getByRole('button', { name: 'Kitchen' })).toHaveAttribute('aria-pressed', 'true')
    expect(screen.getByRole('button', { name: 'Free Wi-Fi' })).toHaveAttribute('aria-pressed', 'false')
  })

  it('toggles chips by click and keyboard, emitting values in option order', async () => {
    const user = userEvent.setup()
    const onChange = vi.fn()
    render(<Controlled initial={['PETS_ALLOWED']} onChange={onChange} />)

    await user.click(screen.getByRole('button', { name: 'Free Wi-Fi' }))
    expect(onChange).toHaveBeenLastCalledWith(['FREE_WIFI', 'PETS_ALLOWED'])

    screen.getByRole('button', { name: 'Pets allowed' }).focus()
    await user.keyboard(' ')
    expect(onChange).toHaveBeenLastCalledWith(['FREE_WIFI'])
    expect(screen.getByRole('button', { name: 'Pets allowed' })).toHaveAttribute('aria-pressed', 'false')
  })

  it('does nothing when disabled', async () => {
    const user = userEvent.setup()
    const onChange = vi.fn()
    render(<Controlled onChange={onChange} disabled />)
    await user.click(screen.getByRole('button', { name: 'Kitchen' }))
    expect(onChange).not.toHaveBeenCalled()
    expect(screen.getByRole('button', { name: 'Kitchen' })).toBeDisabled()
  })

  it('renders nothing selectable for an empty option list', () => {
    render(<ChipGroup label="Amenities" options={[]} value={[]} onChange={vi.fn()} />)
    expect(screen.getByRole('group', { name: 'Amenities' })).toBeEmptyDOMElement()
  })

  it('supports a custom chip template and a visually hidden label', () => {
    render(
      <ChipGroup
        label="Amenities"
        hideLabel
        options={options}
        value={['KITCHEN']}
        onChange={vi.fn()}
        renderChip={({ option, selected }) => `${option.label}${selected ? ' ✓' : ''}`}
      />,
    )
    expect(screen.getByRole('button', { name: 'Kitchen ✓' })).toBeInTheDocument()
    expect(screen.getByText('Amenities')).toHaveClass('sr-only')
  })
})
