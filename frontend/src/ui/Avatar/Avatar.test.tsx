import { render, screen } from '@testing-library/react'

import { Avatar, initialsOf } from '.'

describe('initialsOf', () => {
  it.each([
    ['Sunrise Homestay', 'SH'],
    ['  sunrise   da lat homestay ', 'SD'],
    ['Moc', 'MO'],
    ['', '?'],
  ])('%s → %s', (name, expected) => {
    expect(initialsOf(name)).toBe(expected)
  })
})

describe('Avatar', () => {
  it('shows initials when there is no logo', () => {
    render(<Avatar name="Sunrise Homestay" />)
    expect(screen.getByText('SH')).toHaveAttribute('aria-hidden', 'true')
  })

  it('shows the logo image when there is one', () => {
    const { container } = render(<Avatar name="Sunrise Homestay" imageUrl="https://res.cloudinary.com/x/logo.png" />)
    expect(container.querySelector('img')).toHaveAttribute('src', 'https://res.cloudinary.com/x/logo.png')
  })
})
