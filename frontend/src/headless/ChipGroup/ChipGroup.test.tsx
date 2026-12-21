import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { useState } from 'react'

import { ChipMultiSelect, ChipSingleSelect } from '.'

type Amenity = 'FREE_WIFI' | 'KITCHEN' | 'PETS_ALLOWED'
const amenities = [
  { value: 'FREE_WIFI', label: 'Free Wi-Fi' },
  { value: 'KITCHEN', label: 'Kitchen' },
  { value: 'PETS_ALLOWED', label: 'Pets allowed' },
] as const

describe('ChipMultiSelect', () => {
  it('toggles chips and keeps the option order', async () => {
    const onChange = vi.fn()
    render(<ChipMultiSelect<Amenity> legend="Amenities" options={amenities} value={['PETS_ALLOWED']} onChange={onChange} />)
    expect(screen.getByRole('group', { name: 'Amenities' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Pets allowed' })).toHaveAttribute('aria-pressed', 'true')
    await userEvent.click(screen.getByRole('button', { name: 'Free Wi-Fi' }))
    expect(onChange).toHaveBeenLastCalledWith(['FREE_WIFI', 'PETS_ALLOWED'])
    await userEvent.click(screen.getByRole('button', { name: 'Pets allowed' }))
    expect(onChange).toHaveBeenLastCalledWith([])
  })

  it('describes the group with its error and disables every chip', () => {
    render(<ChipMultiSelect<Amenity> legend="Amenities" options={amenities} value={[]} onChange={() => {}} error="Could not save amenities." disabled />)
    expect(screen.getByRole('group', { name: 'Amenities' })).toHaveAccessibleDescription('Could not save amenities.')
    for (const chip of screen.getAllByRole('button')) expect(chip).toBeDisabled()
  })
})

describe('ChipSingleSelect', () => {
  function Kinds() {
    const [kind, setKind] = useState<string | null>('Hotel')
    return (
      <ChipSingleSelect
        legend="Type of place"
        options={['Resort', 'Hotel', 'Motel/Hostel', 'Homestay'].map((value) => ({ value, label: value }))}
        value={kind}
        onChange={setKind}
        hint="Guests filter by this."
      />
    )
  }

  it('acts as a radio group', async () => {
    render(<Kinds />)
    const group = screen.getByRole('radiogroup', { name: 'Type of place' })
    expect(group).toHaveAccessibleDescription('Guests filter by this.')
    expect(screen.getByRole('radio', { name: 'Hotel' })).toBeChecked()
    await userEvent.click(screen.getByRole('radio', { name: 'Homestay' }))
    expect(screen.getByRole('radio', { name: 'Homestay' })).toBeChecked()
    await userEvent.keyboard('{ArrowLeft}')
    expect(screen.getByRole('radio', { name: 'Motel/Hostel' })).toBeChecked()
  })
})
