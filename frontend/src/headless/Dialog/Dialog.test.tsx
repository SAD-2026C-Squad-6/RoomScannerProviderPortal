import { act, render, renderHook, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

import { Dialog, Drawer, useDialog } from '.'

describe('useDialog', () => {
  it('opens with a payload and keeps it while closing', () => {
    const { result } = renderHook(() => useDialog<string>())
    expect(result.current.isOpen).toBe(false)

    act(() => result.current.open('BK-10482'))
    expect(result.current).toMatchObject({ isOpen: true, payload: 'BK-10482' })

    act(() => result.current.close())
    expect(result.current).toMatchObject({ isOpen: false, payload: 'BK-10482' })
  })

  it('opens without a payload', () => {
    const { result } = renderHook(() => useDialog())
    act(() => result.current.open())
    expect(result.current).toMatchObject({ isOpen: true, payload: null })
  })
})

describe('Dialog', () => {
  it('renders a named dialog with its content and footer', () => {
    render(
      <Dialog open onClose={() => {}} title="Archive room?" description="Its booking history stays." footer={<button type="button">Yes</button>}>
        <p>Body</p>
      </Dialog>,
    )
    const dialog = screen.getByRole('dialog', { name: 'Archive room?' })
    expect(dialog).toHaveAccessibleDescription('Its booking history stays.')
    expect(screen.getByText('Body')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Yes' })).toBeInTheDocument()
  })

  it('closes from the close button and from Escape', async () => {
    const onClose = vi.fn()
    render(<Dialog open onClose={onClose} title="Details" closeLabel="Close details" />)
    await userEvent.click(screen.getByRole('button', { name: 'Close details' }))
    expect(onClose).toHaveBeenCalledTimes(1)

    await userEvent.keyboard('{Escape}')
    expect(onClose).toHaveBeenCalledTimes(2)
  })

  it('renders nothing while closed', () => {
    render(<Dialog open={false} onClose={() => {}} title="Hidden" />)
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })

  it('moves focus into the dialog', async () => {
    render(
      <Dialog open onClose={() => {}} title="Focus">
        <input aria-label="Reason" />
      </Dialog>,
    )
    await waitFor(() => expect(screen.getByRole('dialog').contains(document.activeElement)).toBe(true))
  })
})

describe('Drawer', () => {
  it('renders a named side panel', async () => {
    const onClose = vi.fn()
    render(
      <Drawer open onClose={onClose} title="Linh Tran">
        <p>Stay details</p>
      </Drawer>,
    )
    expect(screen.getByRole('dialog', { name: 'Linh Tran' })).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Close' }))
    expect(onClose).toHaveBeenCalled()
  })
})
