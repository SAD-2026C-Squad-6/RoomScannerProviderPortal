import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

import { Checkbox, FormField, SelectField, TextAreaField, TextField } from '.'

describe('TextField', () => {
  it('labels the input', async () => {
    const onChange = vi.fn()
    render(<TextField label="Room name" value="" onChange={onChange} />)
    const input = screen.getByRole('textbox', { name: 'Room name' })
    await userEvent.type(input, 'A')
    expect(onChange).toHaveBeenCalled()
  })

  it('marks the input invalid and links the error message', () => {
    render(<TextField label="Room name" error="Give the room a name." defaultValue="" />)
    const input = screen.getByRole('textbox', { name: 'Room name' })
    expect(input).toHaveAttribute('aria-invalid', 'true')
    expect(input).toHaveAccessibleDescription('Give the room a name.')
  })

  it('describes the input with its hint', () => {
    render(<TextField label="Guests it sleeps" hint="A whole number, 1 to 20." defaultValue="" />)
    expect(screen.getByRole('textbox', { name: 'Guests it sleeps' })).toHaveAccessibleDescription('A whole number, 1 to 20.')
    expect(screen.getByRole('textbox')).not.toHaveAttribute('aria-invalid')
  })

  it('reads out both the error and the hint', () => {
    render(<TextField label="Units" hint="Identical rooms." error="At least 1." defaultValue="" />)
    expect(screen.getByRole('textbox', { name: 'Units' })).toHaveAccessibleDescription('At least 1. Identical rooms.')
  })

  it('marks optional fields in the label', () => {
    render(<TextField label="Ends" optional defaultValue="" />)
    expect(screen.getByRole('textbox', { name: 'Ends (optional)' })).toBeInTheDocument()
  })

  it('renders an end adornment inside the field', () => {
    render(<TextField label="Password" type="password" endAdornment={<button type="button">Show</button>} defaultValue="" />)
    expect(screen.getByLabelText('Password')).toHaveAttribute('type', 'password')
    expect(screen.getByRole('button', { name: 'Show' })).toBeInTheDocument()
  })
})

describe('SelectField', () => {
  it('labels a native select', async () => {
    const onChange = vi.fn()
    render(
      <SelectField label="Room type" value="DOUBLE" onChange={onChange}>
        <option value="BUNK">Bunk bed</option>
        <option value="DOUBLE">Double bed</option>
      </SelectField>,
    )
    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Room type' }), 'BUNK')
    expect(onChange).toHaveBeenCalled()
  })
})

describe('TextAreaField', () => {
  it('labels a textarea', () => {
    render(<TextAreaField label="Reason for the guest" optional defaultValue="" />)
    expect(screen.getByRole('textbox', { name: 'Reason for the guest (optional)' })).toBeInTheDocument()
  })
})

describe('Checkbox', () => {
  it('toggles through its label', async () => {
    render(<Checkbox label="Show archived" />)
    const box = screen.getByRole('checkbox', { name: 'Show archived' })
    await userEvent.click(screen.getByText('Show archived'))
    expect(box).toBeChecked()
  })
})

describe('FormField', () => {
  it('hands a custom control its id and descriptions', () => {
    render(
      <FormField label="Phone" error="Enter digits only.">
        {(control) => <input {...control} />}
      </FormField>,
    )
    expect(screen.getByRole('textbox', { name: 'Phone' })).toHaveAccessibleDescription('Enter digits only.')
  })

  it('keeps a fixed id when given one', () => {
    render(<FormField id="email" label="Email">{(control) => <input {...control} />}</FormField>)
    expect(screen.getByRole('textbox', { name: 'Email' })).toHaveAttribute('id', 'email')
  })
})
