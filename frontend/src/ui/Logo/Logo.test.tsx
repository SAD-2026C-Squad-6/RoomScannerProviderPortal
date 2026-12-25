import { render, screen } from '@testing-library/react'

import { Logo } from '.'

describe('Logo', () => {
  it('shows the wordmark', () => {
    render(<Logo wordmark="RoomScanner for hosts" />)
    expect(screen.getByText('RoomScanner for hosts')).toBeInTheDocument()
  })

  it('keeps the wordmark for screen readers in compact mode', () => {
    render(<Logo compact />)
    expect(screen.getByText('RoomScanner').className).toContain('max-sm:sr-only')
  })
})
