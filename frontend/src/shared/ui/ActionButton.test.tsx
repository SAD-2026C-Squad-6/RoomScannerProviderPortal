import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'

import { ActionButton } from './ActionButton'
import { actionButtonClasses } from './actionButtonClasses'

describe('ActionButton', () => {
  it('is a plain button by default, so it never submits a form by accident', () => {
    render(<ActionButton>Archive</ActionButton>)
    expect(screen.getByRole('button', { name: 'Archive' })).toHaveAttribute('type', 'button')
  })

  it('uses the variant classes and appends placement classes', () => {
    render(
      <ActionButton variant="danger" className="justify-self-start">
        Archive room
      </ActionButton>,
    )
    expect(screen.getByRole('button')).toHaveAttribute('class', `${actionButtonClasses.danger} justify-self-start`)
  })

  it('passes clicks and accessible names through, and ignores clicks when disabled', async () => {
    const onClick = vi.fn()
    const { rerender } = render(
      <ActionButton aria-label="Archive Pine Twin" onClick={onClick}>
        Archive
      </ActionButton>,
    )
    await userEvent.click(screen.getByRole('button', { name: 'Archive Pine Twin' }))
    expect(onClick).toHaveBeenCalledOnce()

    rerender(
      <ActionButton aria-label="Archive Pine Twin" onClick={onClick} disabled>
        Archive
      </ActionButton>,
    )
    await userEvent.click(screen.getByRole('button'))
    expect(onClick).toHaveBeenCalledOnce()
  })
})
