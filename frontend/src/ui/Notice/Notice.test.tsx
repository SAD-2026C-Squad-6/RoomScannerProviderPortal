import { render, screen } from '@testing-library/react'

import { Notice } from '.'

describe('Notice', () => {
  it('interrupts with role alert for errors', () => {
    render(<Notice tone="error" title="Something went wrong on our side" />)
    expect(screen.getByRole('alert')).toHaveTextContent('Something went wrong on our side')
  })

  it('uses role status for calm messages', () => {
    render(<Notice tone="info">Sign-in is temporarily unavailable.</Notice>)
    expect(screen.getByRole('status')).toHaveTextContent('Sign-in is temporarily unavailable.')
  })

  it('renders its actions', () => {
    render(<Notice tone="warning" actions={<button type="button">Load latest version</button>} />)
    expect(screen.getByRole('button', { name: 'Load latest version' })).toBeInTheDocument()
  })

  it('lets the caller choose the live role', () => {
    render(<Notice tone="error" role="status">Quiet</Notice>)
    expect(screen.getByRole('status')).toHaveTextContent('Quiet')
  })
})
