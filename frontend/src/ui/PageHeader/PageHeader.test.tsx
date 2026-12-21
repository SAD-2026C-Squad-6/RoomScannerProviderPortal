import { render, screen } from '@testing-library/react'

import { Heading, PageHeader } from '.'

describe('PageHeader', () => {
  it('renders one h1 with its eyebrow, description and actions', () => {
    render(
      <PageHeader
        eyebrow="Thursday 10 December"
        title="Rooms"
        description="One listing per room type."
        back={<a href="/rooms">All rooms</a>}
        actions={<button type="button">Add room</button>}
      />,
    )
    expect(screen.getByRole('heading', { level: 1, name: 'Rooms' })).toBeInTheDocument()
    expect(screen.getByText('Thursday 10 December')).toBeInTheDocument()
    expect(screen.getByText('One listing per room type.')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'All rooms' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Add room' })).toBeInTheDocument()
  })

  it('uses the hero size for headlines', () => {
    render(<PageHeader size="hero" title="Two guests are waiting on you." />)
    expect(screen.getByRole('heading', { level: 1 }).className).toContain('text-hero')
  })
})

describe('Heading', () => {
  it('renders an h2 by default', () => {
    render(<Heading>Photos</Heading>)
    expect(screen.getByRole('heading', { level: 2, name: 'Photos' })).toBeInTheDocument()
  })

  it('renders other levels and sizes', () => {
    render(
      <Heading as="h3" size="sm" id="t">
        Linh Tran
      </Heading>,
    )
    const heading = screen.getByRole('heading', { level: 3, name: 'Linh Tran' })
    expect(heading).toHaveAttribute('id', 't')
    expect(heading.className).toContain('text-[17px]')
  })
})
