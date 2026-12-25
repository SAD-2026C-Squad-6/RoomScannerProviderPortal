import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

import { makeRoom } from '@/test/fixtures/rooms'

import { RoomList } from './RoomList'

const base = {
  rooms: [makeRoom({ id: 'a', name: 'Room A' }), makeRoom({ id: 'b', name: 'Room B' })],
  status: 'success' as const,
  error: null,
  onRetry: vi.fn(),
  hasMore: false,
  loadingMore: false,
  loadMoreError: null,
  onLoadMore: vi.fn(),
  empty: 'No rooms yet.',
}

describe('RoomList', () => {
  it('renders a row per room in the list card, with its branch, and opens the chosen one', async () => {
    const user = userEvent.setup()
    const onSelectRoom = vi.fn()
    const rooms = [makeRoom({ id: 'a', name: 'Room A', branchId: 'br-1' }), makeRoom({ id: 'b', name: 'Room B', branchId: 'br-unknown' })]
    render(<RoomList {...base} rooms={rooms} branchNames={{ 'br-1': 'Sunrise Da Lat' }} roomHref={(id) => `/rooms/${id}`} onSelectRoom={onSelectRoom} />)

    const list = screen.getByRole('region', { name: 'Room list' })
    expect(within(list).getAllByRole('article')).toHaveLength(2)
    expect(screen.getByText('Sunrise Da Lat, Double · Sleeps 2')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Room B' })).toHaveAttribute('href', '/rooms/b')
    await user.click(screen.getByRole('link', { name: 'Room A' }))
    expect(onSelectRoom).toHaveBeenCalledWith('a')
  })

  it('shows skeletons while loading', () => {
    render(<RoomList {...base} status="loading" rooms={[]} />)
    expect(screen.getByRole('list', { name: 'Loading rooms' })).toHaveAttribute('aria-busy', 'true')
    expect(screen.getAllByTestId('room-skeleton')).toHaveLength(4)
  })

  it('shows the empty message', () => {
    render(<RoomList {...base} rooms={[]} />)
    expect(within(screen.getByRole('region', { name: 'Room list' })).getByText('No rooms yet.')).toBeInTheDocument()
    expect(screen.queryByRole('article')).not.toBeInTheDocument()
  })

  it('shows the error with a retry', async () => {
    const user = userEvent.setup()
    const onRetry = vi.fn()
    render(<RoomList {...base} status="error" error="Rooms could not be loaded." rooms={[]} onRetry={onRetry} />)
    expect(screen.getByRole('alert')).toHaveTextContent('Rooms could not be loaded.')
    await user.click(screen.getByRole('button', { name: 'Try again' }))
    expect(onRetry).toHaveBeenCalled()
  })

  it('loads more on demand and shows progress and failures', async () => {
    const user = userEvent.setup()
    const onLoadMore = vi.fn()
    const { rerender } = render(<RoomList {...base} hasMore onLoadMore={onLoadMore} />)

    await user.click(screen.getByRole('button', { name: 'Load more rooms' }))
    expect(onLoadMore).toHaveBeenCalled()

    rerender(<RoomList {...base} hasMore loadingMore onLoadMore={onLoadMore} />)
    expect(screen.getByRole('button', { name: 'Loading…' })).toBeDisabled()

    rerender(<RoomList {...base} hasMore loadMoreError="More rooms could not be loaded." onLoadMore={onLoadMore} />)
    expect(screen.getByRole('alert')).toHaveTextContent('More rooms could not be loaded.')
    expect(screen.queryByRole('button', { name: 'Load more rooms' })).not.toBeInTheDocument()
  })
})
