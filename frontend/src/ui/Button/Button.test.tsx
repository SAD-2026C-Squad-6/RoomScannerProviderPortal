import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

import { Button, buttonStyles } from '.'

describe('Button', () => {
  it('renders a type="button" by default and calls onClick', async () => {
    const onClick = vi.fn()
    render(<Button onClick={onClick}>Save room</Button>)
    const button = screen.getByRole('button', { name: 'Save room' })
    expect(button).toHaveAttribute('type', 'button')
    await userEvent.click(button)
    expect(onClick).toHaveBeenCalledTimes(1)
  })

  it('submits forms when asked to', () => {
    render(<Button type="submit">Sign in</Button>)
    expect(screen.getByRole('button', { name: 'Sign in' })).toHaveAttribute('type', 'submit')
  })

  it('blocks clicks and reports busy while loading', async () => {
    const onClick = vi.fn()
    render(
      <Button loading loadingText="Saving…" onClick={onClick}>
        Save
      </Button>,
    )
    const button = screen.getByRole('button', { name: 'Saving…' })
    expect(button).toHaveAttribute('aria-busy', 'true')
    expect(button).toHaveAttribute('aria-disabled', 'true')
    await userEvent.click(button)
    expect(onClick).not.toHaveBeenCalled()
  })

  it('does nothing when disabled', async () => {
    const onClick = vi.fn()
    render(
      <Button disabled onClick={onClick}>
        Save
      </Button>,
    )
    await userEvent.click(screen.getByRole('button', { name: 'Save' }))
    expect(onClick).not.toHaveBeenCalled()
  })

  it('applies the variant and size classes', () => {
    render(
      <Button variant="danger" size="md" className="extra">
        Decline
      </Button>,
    )
    const button = screen.getByRole('button', { name: 'Decline' })
    expect(button.className).toContain('bg-danger')
    expect(button.className).toContain('h-10')
    expect(button.className).toContain('extra')
  })
})

describe('buttonStyles', () => {
  it('defaults to a large primary pill', () => {
    const classes = buttonStyles()
    expect(classes).toContain('bg-ink')
    expect(classes).toContain('h-11')
    expect(classes).toContain('rounded-full')
  })

  it('gives text links no pill height', () => {
    const classes = buttonStyles({ variant: 'link', size: 'lg' })
    expect(classes).toContain('underline')
    expect(classes).not.toContain('h-11')
  })

  it('stretches when fullWidth is set', () => {
    expect(buttonStyles({ fullWidth: true })).toContain('w-full')
  })
})
