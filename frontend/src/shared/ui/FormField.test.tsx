import { render, screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'

import { FormField } from './FormField'

describe('FormField', () => {
  it('names the control with its label and reads the hint with it', () => {
    render(<FormField label="Room name" hint="Guests see this.">{(c) => <input {...c} />}</FormField>)
    const input = screen.getByRole('textbox', { name: 'Room name' })
    expect(input).toHaveAccessibleDescription('Guests see this.')
    expect(input).toHaveAttribute('aria-invalid', 'false')
  })

  it('shows the error instead of the hint and marks the control invalid', () => {
    render(
      <FormField label="Room name" hint="Guests see this." error="Give the room a name guests will see.">
        {(c) => <input {...c} />}
      </FormField>,
    )
    const input = screen.getByRole('textbox', { name: 'Room name' })
    expect(input).toHaveAccessibleDescription('Give the room a name guests will see.')
    expect(input).toHaveAttribute('aria-invalid', 'true')
    expect(screen.queryByText('Guests see this.')).not.toBeInTheDocument()
  })
})
