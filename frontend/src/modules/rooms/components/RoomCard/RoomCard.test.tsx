import { fireEvent, render, renderHook, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

import { makeRoom, ROOM_ID } from '@/test/fixtures/rooms'

import { RoomCard } from './RoomCard'
import { useRoomCard } from './useRoomCard'

describe('useRoomCard', () => {
  it('derives labels, status and cover from the room', () => {
    const { result } = renderHook(() => useRoomCard(makeRoom({ amenities: ['FREE_WIFI', 'SAUNA_X'] }), true))
    expect(result.current).toMatchObject({
      title: 'Deluxe Sea View',
      summary: 'Double · Sleeps 2',
      status: { label: 'Active', tone: 'success' },
      cover: { src: 'https://cdn.test/t1.jpg', alt: 'Deluxe Sea View, cover image' },
      imageCount: 2,
      amenityLabels: ['Free Wi-Fi', 'Sauna x'],
      editable: true,
      selected: true,
      branchName: null,
      statusReason: null,
    })
  })

  it('shows a refused draft’s reason and handles a room without photos or known codes', () => {
    const { result } = renderHook(() =>
      useRoomCard(makeRoom({ status: 'DRAFT', statusReason: 'Price below minimum.', images: [], roomType: 'SUITE' as string })),
    )
    expect(result.current.status.label).toBe('Publishing…')
    expect(result.current.statusReason).toBe('Price below minimum.')
    expect(result.current.cover).toBeNull()
    expect(result.current.summary).toBe('Suite · Sleeps 2')
    expect(result.current.editable).toBe(false)
  })
})

describe('RoomCard', () => {
  it('renders a list row with cover, name, branch and type, amenities, photo count and status', () => {
    render(<RoomCard room={makeRoom({ amenities: ['FREE_WIFI', 'KITCHEN'] })} branchName="Sunrise Da Lat" />)
    const row = screen.getByRole('article', { name: 'Deluxe Sea View' })
    expect(within(row).getByRole('img', { name: 'Deluxe Sea View, cover image' })).toBeInTheDocument()
    expect(within(row).getByRole('heading', { level: 3, name: 'Deluxe Sea View' })).toBeInTheDocument()
    expect(within(row).getByText('Sunrise Da Lat, Double · Sleeps 2')).toBeInTheDocument()
    expect(within(row).getByText('Free Wi-Fi, Kitchen')).toBeInTheDocument()
    expect(within(row).getByText('2 photos')).toBeInTheDocument()
    expect(within(row).getByText('Active')).toBeInTheDocument()
  })

  it('links the name to the room’s page and navigates in-app on a plain click', async () => {
    const user = userEvent.setup()
    const onSelect = vi.fn()
    render(<RoomCard room={makeRoom()} href="/rooms/r-1" onSelect={onSelect} selected />)
    const link = screen.getByRole('link', { name: 'Deluxe Sea View' })
    expect(link).toHaveAttribute('href', '/rooms/r-1')
    expect(link).toHaveAttribute('aria-current', 'page')
    await user.click(link)
    expect(onSelect).toHaveBeenCalledWith(ROOM_ID)
  })

  it('leaves a modified click (open in new tab) to the browser', () => {
    const onSelect = vi.fn()
    render(<RoomCard room={makeRoom()} href="/rooms/r-1" onSelect={onSelect} />)
    fireEvent.click(screen.getByRole('link', { name: 'Deluxe Sea View' }), { metaKey: true })
    expect(onSelect).not.toHaveBeenCalled()
  })

  it('shows a placeholder without photos, the reason a draft was refused, and no amenities', () => {
    render(<RoomCard room={makeRoom({ images: [], amenities: [], status: 'DRAFT', statusReason: 'Quantity must be at least 1.' })} />)
    expect(screen.getByText('No photos yet')).toBeInTheDocument()
    expect(screen.getByText('Not published: Quantity must be at least 1.')).toBeInTheDocument()
    expect(screen.getByText('0 photos')).toBeInTheDocument()
    expect(screen.getByText('No amenities listed')).toBeInTheDocument()
    expect(screen.getByText('Double · Sleeps 2')).toBeInTheDocument()
    expect(screen.queryByRole('link')).not.toBeInTheDocument()
  })

  it('renders the summary layout as a page header with status, hint and actions', () => {
    render(
      <RoomCard
        room={makeRoom({ status: 'ARCHIVE_PENDING' })}
        layout="summary"
        headingLevel={1}
        branchName="Sunrise Da Lat"
        actions={<button type="button">Archive</button>}
      />,
    )
    expect(screen.getByRole('heading', { level: 1, name: 'Deluxe Sea View' })).toBeInTheDocument()
    expect(screen.getByText('Sunrise Da Lat · Double · Sleeps 2')).toBeInTheDocument()
    expect(screen.getByText('Archiving…')).toBeInTheDocument()
    expect(screen.getByText(/can no longer be edited/)).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Archive' })).toBeInTheDocument()
  })

  it('hands the derived state to a custom template (headless use)', () => {
    render(<RoomCard room={makeRoom()}>{(state) => <p>{`${state.title} – ${state.status.label} – ${state.amenityLabels.join(', ')}`}</p>}</RoomCard>)
    expect(screen.getByText('Deluxe Sea View – Active – Free Wi-Fi')).toBeInTheDocument()
    expect(screen.queryByRole('article')).not.toBeInTheDocument()
  })
})
