import { render, screen } from '@testing-library/react'

import { EmptyState } from '.'

describe('EmptyState', () => {
  it('explains the empty list and offers the next step', () => {
    render(
      <EmptyState
        title="No rooms at Sunrise Hanoi yet."
        description="Add one so guests can book this branch."
        action={<button type="button">Add room</button>}
      />,
    )
    expect(screen.getByText('No rooms at Sunrise Hanoi yet.')).toBeInTheDocument()
    expect(screen.getByText('Add one so guests can book this branch.')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Add room' })).toBeInTheDocument()
  })
})
