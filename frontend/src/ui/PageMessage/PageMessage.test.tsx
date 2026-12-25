import { render, screen } from '@testing-library/react'

import { PageMessage } from '.'

describe('PageMessage', () => {
  it('shows the title, message and next step', () => {
    render(
      <PageMessage title="Check your email" titleAs="h1" eyebrow="Account created" tone="success" actions={<a href="/login">Go to sign in</a>}>
        <p>We sent a link to you.</p>
      </PageMessage>,
    )
    expect(screen.getByRole('heading', { level: 1, name: 'Check your email' })).toBeInTheDocument()
    expect(screen.getByText('Account created')).toBeInTheDocument()
    expect(screen.getByText('We sent a link to you.')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Go to sign in' })).toBeInTheDocument()
  })

  it('uses an h2 without a tick by default', () => {
    const { container } = render(<PageMessage title="This room isn’t in your catalogue" />)
    expect(screen.getByRole('heading', { level: 2 })).toBeInTheDocument()
    expect(container.querySelector('[aria-hidden="true"]')).toBeNull()
  })
})
