import { render, screen } from '@testing-library/react'

import { Badge, CountBadge } from '.'

describe('Badge', () => {
  it('renders its label with the tone classes', () => {
    render(<Badge tone="success">Confirmed</Badge>)
    expect(screen.getByText('Confirmed').className).toContain('bg-sage-50')
  })

  it('defaults to the neutral small badge', () => {
    render(<Badge>Draft</Badge>)
    const badge = screen.getByText('Draft')
    expect(badge.className).toContain('bg-sunken')
    expect(badge.className).toContain('text-xs')
  })
})

describe('CountBadge', () => {
  it('shows the number with an accessible label', () => {
    render(<CountBadge count={4} label="4 waiting" />)
    expect(screen.getByText('4')).toHaveAttribute('aria-hidden', 'true')
    expect(screen.getByText('4 waiting')).toBeInTheDocument()
  })

  it('renders nothing for zero', () => {
    const { container } = render(<CountBadge count={0} label="none waiting" />)
    expect(container).toBeEmptyDOMElement()
  })
})
