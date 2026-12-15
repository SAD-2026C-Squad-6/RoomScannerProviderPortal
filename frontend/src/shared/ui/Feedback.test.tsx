import { render, screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'

import { ActionButton } from './ActionButton'
import { EmptyState, Skeleton } from './Feedback'

describe('Skeleton', () => {
  it('is hidden from screen readers and keeps the caller’s size classes', () => {
    const { container } = render(<Skeleton className="h-4 w-2/3" />)
    const block = container.firstElementChild
    expect(block).toHaveAttribute('aria-hidden', 'true')
    expect(block).toHaveClass('animate-pulse', 'h-4', 'w-2/3')
  })
})

describe('EmptyState', () => {
  it('shows the message as a list item when asked, with no alert role', () => {
    render(
      <ul>
        <EmptyState as="li">No rooms at Sunrise Hoi An yet.</EmptyState>
      </ul>,
    )
    expect(screen.getByRole('listitem')).toHaveTextContent('No rooms at Sunrise Hoi An yet.')
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('announces a failure as an alert, with its next step inside', () => {
    render(
      <EmptyState role="alert" action={<ActionButton>Try again</ActionButton>}>
        Something went wrong on our side.
      </EmptyState>,
    )
    const alert = screen.getByRole('alert')
    expect(alert.tagName).toBe('DIV')
    expect(alert).toHaveTextContent('Something went wrong on our side.')
    expect(alert).toContainElement(screen.getByRole('button', { name: 'Try again' }))
  })
})
