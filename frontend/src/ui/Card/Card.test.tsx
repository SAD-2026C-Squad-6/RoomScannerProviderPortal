import { render, screen } from '@testing-library/react'

import { Card } from '.'

describe('Card', () => {
  it('renders a raised div by default', () => {
    render(<Card>Body</Card>)
    const card = screen.getByText('Body')
    expect(card.tagName).toBe('DIV')
    expect(card.className).toContain('shadow-card')
  })

  it('renders as another element with its attributes', () => {
    render(
      <Card as="section" variant="dashed" aria-label="Next step">
        Add a room
      </Card>,
    )
    const section = screen.getByRole('region', { name: 'Next step' })
    expect(section.tagName).toBe('SECTION')
    expect(section.className).toContain('border-dashed')
  })

  it('drops padding and clips content for list cards', () => {
    render(<Card padding="none">List</Card>)
    expect(screen.getByText('List').className).toContain('overflow-hidden')
  })
})
