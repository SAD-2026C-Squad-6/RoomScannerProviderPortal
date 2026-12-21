import { act, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

import { AsyncContent, ConflictNotice, CopyButton, ErrorPage } from '.'

const serverError = {
  kind: 'server',
  title: 'Something went wrong on our side',
  message: 'Your last change may not be saved. Try again.',
  reference: '4f9c2a71-0b3e',
  retryable: true,
}

describe('ErrorPage', () => {
  it('explains the failure, offers a retry and the support reference', async () => {
    const onRetry = vi.fn()
    render(<ErrorPage error={serverError} onRetry={onRetry} />)
    expect(screen.getByRole('heading', { level: 1, name: 'Something went wrong on our side' })).toBeInTheDocument()
    expect(screen.getByText('4f9c2a71-0b3e')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Try again' }))
    expect(onRetry).toHaveBeenCalled()
    expect(screen.getByRole('button', { name: 'Copy reference' })).toBeInTheDocument()
  })

  it('offers only the page’s own next step when retrying won’t help', () => {
    render(
      <ErrorPage
        error={{ title: 'This room isn’t in your catalogue', message: 'The link may be wrong.', retryable: false }}
        onRetry={() => {}}
        actions={<a href="/rooms">Back to Rooms</a>}
      />,
    )
    expect(screen.queryByRole('button', { name: 'Try again' })).not.toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Back to Rooms' })).toBeInTheDocument()
  })
})

describe('CopyButton', () => {
  it('copies and confirms', async () => {
    const user = userEvent.setup()
    const writeText = vi.spyOn(navigator.clipboard, 'writeText').mockResolvedValue()
    render(<CopyButton text="ref-1" />)
    await user.click(screen.getByRole('button', { name: 'Copy reference' }))
    expect(writeText).toHaveBeenCalledWith('ref-1')
    expect(await screen.findByRole('button', { name: 'Copied' })).toBeInTheDocument()
  })

  it('goes back to its label after two seconds', async () => {
    vi.useFakeTimers()
    vi.spyOn(navigator.clipboard, 'writeText').mockResolvedValue()
    render(<CopyButton text="ref-1" />)
    await act(async () => {
      screen.getByRole('button').click()
    })
    expect(screen.getByRole('button')).toHaveTextContent('Copied')
    act(() => vi.advanceTimersByTime(2000))
    expect(screen.getByRole('button')).toHaveTextContent('Copy reference')
    vi.useRealTimers()
  })
})

describe('AsyncContent', () => {
  it('shows loading, then content', () => {
    const { rerender } = render(
      <AsyncContent status="loading">
        <p>Room</p>
      </AsyncContent>,
    )
    expect(screen.getByLabelText('Loading')).toHaveAttribute('aria-busy', 'true')
    rerender(
      <AsyncContent status="success">
        <p>Room</p>
      </AsyncContent>,
    )
    expect(screen.getByText('Room')).toBeInTheDocument()
  })

  it('replaces the content with the error', () => {
    render(
      <AsyncContent status="error" error={serverError} onRetry={() => {}}>
        <p>Room</p>
      </AsyncContent>,
    )
    expect(screen.queryByText('Room')).not.toBeInTheDocument()
    expect(screen.getByRole('heading', { level: 2, name: 'Something went wrong on our side' })).toBeInTheDocument()
  })
})

describe('ConflictNotice', () => {
  it('asks the host to reload the latest version', async () => {
    const onReload = vi.fn()
    render(<ConflictNotice subject="room" onReload={onReload} />)
    expect(screen.getByRole('alert')).toHaveTextContent('Someone saved this room while you were editing.')
    await userEvent.click(screen.getByRole('button', { name: 'Load latest version' }))
    expect(onReload).toHaveBeenCalled()
  })
})
