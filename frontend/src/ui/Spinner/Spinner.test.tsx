import { render, screen } from '@testing-library/react'

import { Spinner } from '.'

describe('Spinner', () => {
  it('is decorative without a label', () => {
    const { container } = render(<Spinner />)
    expect(container.querySelector('svg')).toHaveAttribute('aria-hidden', 'true')
  })

  it('is announced with a label', () => {
    render(<Spinner label="Loading rooms" />)
    expect(screen.getByRole('img', { name: 'Loading rooms' })).toBeInTheDocument()
  })
})
