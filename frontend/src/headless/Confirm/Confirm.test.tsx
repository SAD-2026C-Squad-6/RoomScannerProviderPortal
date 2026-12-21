import { act, render, renderHook, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

import { ConfirmDialog, InlineConfirm, useConfirm, type ConfirmState } from '.'

describe('useConfirm', () => {
  it('asks, then runs the action with the payload only on confirm', async () => {
    const onConfirm = vi.fn().mockResolvedValue(undefined)
    const { result } = renderHook(() => useConfirm<string>({ onConfirm }))

    act(() => result.current.ask('room-1'))
    expect(result.current).toMatchObject({ status: 'asking', payload: 'room-1', isAsking: true })
    expect(onConfirm).not.toHaveBeenCalled()

    await act(() => result.current.confirm())
    expect(onConfirm).toHaveBeenCalledWith('room-1')
    expect(result.current.status).toBe('idle')
  })

  it('never acts when cancelled', () => {
    const onConfirm = vi.fn()
    const { result } = renderHook(() => useConfirm<string>({ onConfirm }))
    act(() => result.current.ask('room-1'))
    act(() => result.current.cancel())
    expect(result.current.status).toBe('idle')
    expect(onConfirm).not.toHaveBeenCalled()
  })

  it('keeps the question open with the error when the action fails', async () => {
    const failure = new Error('offline')
    const { result } = renderHook(() => useConfirm<string>({ onConfirm: () => Promise.reject(failure) }))
    act(() => result.current.ask('room-1'))
    await act(() => result.current.confirm())
    expect(result.current).toMatchObject({ status: 'asking', error: failure, payload: 'room-1' })
  })

  it('is pending while the action runs and ignores cancel and repeat confirms', async () => {
    let finish: () => void = () => {}
    const onConfirm = vi.fn(() => new Promise<void>((resolve) => (finish = resolve)))
    const { result } = renderHook(() => useConfirm({ onConfirm }))

    act(() => result.current.ask())
    let running: Promise<void> = Promise.resolve()
    act(() => {
      running = result.current.confirm()
    })
    expect(result.current.isPending).toBe(true)

    act(() => result.current.cancel())
    act(() => void result.current.confirm())
    expect(result.current.isPending).toBe(true)
    expect(onConfirm).toHaveBeenCalledTimes(1)

    await act(async () => {
      finish()
      await running
    })
    expect(result.current.status).toBe('idle')
  })

  it('does nothing when confirm is called without a question', async () => {
    const onConfirm = vi.fn()
    const { result } = renderHook(() => useConfirm({ onConfirm }))
    await act(() => result.current.confirm())
    expect(onConfirm).not.toHaveBeenCalled()
  })
})

function InlineHarness({ onConfirm, error }: { onConfirm: () => Promise<unknown> | unknown; error?: (state: ConfirmState<string>) => string | undefined }) {
  const state = useConfirm<string>({ onConfirm })
  return (
    <div>
      <button type="button" onClick={() => state.ask('attic')}>
        Archive
      </button>
      <InlineConfirm
        state={state}
        title="Archive Attic Single?"
        message="Guests will no longer see it or be able to book it."
        confirmLabel="Archive room"
        pendingLabel="Archiving…"
        error={error?.(state)}
      />
    </div>
  )
}

describe('InlineConfirm', () => {
  it('stays hidden until asked, then focuses the question', async () => {
    render(<InlineHarness onConfirm={() => {}} />)
    expect(screen.queryByRole('group')).not.toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: 'Archive' }))
    const group = screen.getByRole('group', { name: 'Archive Attic Single?' })
    expect(group).toHaveTextContent('Guests will no longer see it or be able to book it.')
    expect(group).toHaveFocus()
  })

  it('"Keep it" closes without acting and returns focus to the trigger', async () => {
    const onConfirm = vi.fn()
    render(<InlineHarness onConfirm={onConfirm} />)
    const trigger = screen.getByRole('button', { name: 'Archive' })
    await userEvent.click(trigger)
    await userEvent.click(screen.getByRole('button', { name: 'Keep it' }))
    expect(screen.queryByRole('group')).not.toBeInTheDocument()
    expect(onConfirm).not.toHaveBeenCalled()
    expect(trigger).toHaveFocus()
  })

  it('Escape closes without acting', async () => {
    const onConfirm = vi.fn()
    render(<InlineHarness onConfirm={onConfirm} />)
    await userEvent.click(screen.getByRole('button', { name: 'Archive' }))
    await userEvent.keyboard('{Escape}')
    expect(screen.queryByRole('group')).not.toBeInTheDocument()
    expect(onConfirm).not.toHaveBeenCalled()
  })

  it('confirms, shows the pending label, then closes', async () => {
    let finish: () => void = () => {}
    const onConfirm = vi.fn(() => new Promise<void>((resolve) => (finish = resolve)))
    render(<InlineHarness onConfirm={onConfirm} />)
    await userEvent.click(screen.getByRole('button', { name: 'Archive' }))
    await userEvent.click(screen.getByRole('button', { name: 'Archive room' }))

    expect(screen.getByRole('button', { name: 'Archiving…' })).toHaveAttribute('aria-busy', 'true')
    expect(screen.getByRole('button', { name: 'Keep it' })).toBeDisabled()
    expect(onConfirm).toHaveBeenCalledWith('attic')

    await act(async () => finish())
    await waitFor(() => expect(screen.queryByRole('group')).not.toBeInTheDocument())
  })

  it('shows the mapped error and lets the user retry', async () => {
    const onConfirm = vi.fn().mockRejectedValueOnce(new Error('down')).mockResolvedValueOnce(undefined)
    render(<InlineHarness onConfirm={onConfirm} error={(state) => (state.error ? 'Could not archive. Try again.' : undefined)} />)
    await userEvent.click(screen.getByRole('button', { name: 'Archive' }))
    await userEvent.click(screen.getByRole('button', { name: 'Archive room' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Could not archive. Try again.')

    await userEvent.click(screen.getByRole('button', { name: 'Archive room' }))
    await waitFor(() => expect(screen.queryByRole('group')).not.toBeInTheDocument())
    expect(onConfirm).toHaveBeenCalledTimes(2)
  })
})

function DialogHarness({ onConfirm }: { onConfirm: () => void }) {
  const state = useConfirm({ onConfirm })
  return (
    <div>
      <button type="button" onClick={() => state.ask()}>
        Cancel package
      </button>
      <ConfirmDialog state={state} title="Cancel Winter Saver?" message="Rooms using it stop offering the discount." confirmLabel="Cancel package">
        <p>Existing bookings keep their price.</p>
      </ConfirmDialog>
    </div>
  )
}

describe('ConfirmDialog', () => {
  it('opens as a named dialog with "Keep it" focused first', async () => {
    render(<DialogHarness onConfirm={() => {}} />)
    await userEvent.click(screen.getByRole('button', { name: 'Cancel package' }))
    const dialog = screen.getByRole('dialog', { name: 'Cancel Winter Saver?' })
    expect(dialog).toHaveAccessibleDescription('Rooms using it stop offering the discount.')
    expect(screen.getByText('Existing bookings keep their price.')).toBeInTheDocument()
    await waitFor(() => expect(screen.getByRole('button', { name: 'Keep it' })).toHaveFocus())
  })

  it('dismissing with Escape never acts', async () => {
    const onConfirm = vi.fn()
    render(<DialogHarness onConfirm={onConfirm} />)
    await userEvent.click(screen.getByRole('button', { name: 'Cancel package' }))
    await userEvent.keyboard('{Escape}')
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    expect(onConfirm).not.toHaveBeenCalled()
  })

  it('acts only from the red button', async () => {
    const onConfirm = vi.fn()
    render(<DialogHarness onConfirm={onConfirm} />)
    await userEvent.click(screen.getByRole('button', { name: 'Cancel package' }))
    const dialog = screen.getByRole('dialog')
    const confirm = Array.from(dialog.querySelectorAll('button')).find((button) => button.textContent === 'Cancel package')
    await userEvent.click(confirm as HTMLButtonElement)
    expect(onConfirm).toHaveBeenCalledTimes(1)
  })
})
