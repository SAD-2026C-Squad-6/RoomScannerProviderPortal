import { render } from '@testing-library/react'

import { Skeleton } from '.'

describe('Skeleton', () => {
  it('is hidden from assistive technology', () => {
    const { container } = render(<Skeleton className="h-10" />)
    expect(container.firstChild).toHaveAttribute('aria-hidden', 'true')
  })

  it('renders the requested number of lines', () => {
    const { container } = render(<Skeleton lines={3} />)
    expect(container.firstChild?.childNodes).toHaveLength(3)
  })
})
