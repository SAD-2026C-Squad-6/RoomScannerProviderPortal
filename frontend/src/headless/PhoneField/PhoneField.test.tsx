import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { useState } from 'react'

import { PhoneField, type DialCodeOption } from '.'

const options: DialCodeOption[] = [
  { country: 'KH', countryName: 'Cambodia', dialCode: '+855' },
  { country: 'TH', countryName: 'Thailand', dialCode: '+66' },
  { country: 'VN', countryName: 'Vietnam', dialCode: '+84' },
]

function Phone({ error, onCountry = () => {} }: { error?: string; onCountry?: (code: string | null) => void }) {
  const [country, setCountry] = useState<string | null>('VN')
  const [number, setNumber] = useState('')
  return (
    <PhoneField
      label="Phone"
      id="phone"
      country={country}
      onCountryChange={(code) => {
        setCountry(code)
        onCountry(code)
      }}
      number={number}
      onNumberChange={setNumber}
      options={options}
      error={error}
    />
  )
}

describe('PhoneField', () => {
  it('explains a missing code on the code field as well as the number', async () => {
    function NoCode() {
      return <PhoneField label="Phone" id="phone" country={null} onCountryChange={() => {}} number="" onNumberChange={() => {}} options={options} error="Choose a country code." />
    }
    render(<NoCode />)
    expect(screen.getByRole('combobox', { name: 'Country code' })).toHaveAccessibleDescription('Choose a country code.')
    expect(screen.getByRole('textbox', { name: 'Phone number' })).toHaveAccessibleDescription('Choose a country code.')
  })

  it('groups the code and number under one label', () => {
    render(<Phone />)
    expect(screen.getByRole('group', { name: 'Phone' })).toBeInTheDocument()
    expect(screen.getByRole('combobox', { name: 'Country code' })).toHaveValue('+84')
    expect(screen.getByRole('textbox', { name: 'Phone number' })).toHaveAttribute('type', 'tel')
  })

  it('finds a dial code by country name', async () => {
    const onCountry = vi.fn()
    render(<Phone onCountry={onCountry} />)
    const code = screen.getByRole('combobox', { name: 'Country code' })
    await userEvent.clear(code)
    await userEvent.type(code, 'thai')
    expect(screen.getAllByRole('option')).toHaveLength(1)
    await userEvent.click(screen.getByRole('option', { name: /Thailand/ }))
    expect(onCountry).toHaveBeenCalledWith('TH')
    expect(code).toHaveValue('+66')
  })

  it('finds a dial code by number', async () => {
    render(<Phone />)
    const code = screen.getByRole('combobox', { name: 'Country code' })
    await userEvent.clear(code)
    await userEvent.type(code, '+855')
    expect(screen.getByRole('option')).toHaveTextContent('Cambodia+855')
  })

  it('links the error to the number', async () => {
    render(<Phone error="Enter up to 12 digits, without the country code." />)
    const number = screen.getByRole('textbox', { name: 'Phone number' })
    expect(number).toHaveAttribute('aria-invalid', 'true')
    expect(number).toHaveAccessibleDescription('Enter up to 12 digits, without the country code.')
    await userEvent.type(number, '912345678')
    expect(number).toHaveValue('912345678')
  })
})

it('keeps the number label when given a fixed id (for error focus)', () => {
  render(<PhoneField label="Phone" id="fixed" options={[]} country={null} onCountryChange={() => {}} number="" onNumberChange={() => {}} />)
  expect(screen.getByRole('textbox', { name: 'Phone number' })).toHaveAttribute('id', 'fixed')
})
