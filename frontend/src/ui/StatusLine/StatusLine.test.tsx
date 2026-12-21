import { render, screen } from '@testing-library/react'

import { StatusLine } from '.'

describe('StatusLine', () => {
  it('announces a saved change politely', () => {
    render(<StatusLine>Saved. Guests see the new details now.</StatusLine>)
    expect(screen.getByRole('status')).toHaveTextContent('Saved. Guests see the new details now.')
  })

  it('shows an action next to the message', () => {
    render(<StatusLine action={<button type="button">Undo</button>}>Attic Single is archived.</StatusLine>)
    expect(screen.getByRole('button', { name: 'Undo' })).toBeInTheDocument()
  })

  it('stays mounted but empty when idle, without its action', () => {
    render(<StatusLine action={<button type="button">Undo</button>} />)
    expect(screen.getByRole('status')).toBeEmptyDOMElement()
  })

  it('uses an alert for error lines', () => {
    render(<StatusLine tone="error">beach.gif is not a JPEG or PNG.</StatusLine>)
    expect(screen.getByRole('alert')).toBeInTheDocument()
  })
})
