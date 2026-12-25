import { act, render, renderHook, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

import { HeadlessList, useHeadlessList, useLoadMoreSentinel, type HeadlessListProps } from '.'

interface Row {
  id: string
  name: string
}

const rows: Row[] = [
  { id: 'r1', name: 'Deluxe Double' },
  { id: 'r2', name: 'Family Suite' },
]

function renderList(props: Partial<HeadlessListProps<Row>> = {}) {
  return render(
    <HeadlessList<Row>
      items={rows}
      getKey={(row) => row.id}
      status="success"
      label="Rooms"
      renderItem={(row, { index, actions }) => (
        <div>
          <span>{`${index + 1}. ${row.name}`}</span>
          {actions}
        </div>
      )}
      {...props}
    />,
  )
}

describe('useHeadlessList', () => {
  it.each([
    ['loading', 0, 'loading', false],
    ['error', 0, 'error', false],
    ['success', 0, 'empty', false],
    ['success', 2, 'items', false],
    ['loading', 2, 'items', false],
    ['error', 2, 'items', true],
  ] as const)('%s with %i items → %s', (status, itemCount, view, staleError) => {
    const { result } = renderHook(() => useHeadlessList({ status, itemCount }))
    expect(result.current).toEqual({ view, staleError })
  })
})

describe('HeadlessList', () => {
  it('renders each entry with the page template and its actions', () => {
    renderList({ renderActions: (row) => <button type="button">{`Archive ${row.name}`}</button> })
    const list = screen.getByRole('list', { name: 'Rooms' })
    expect(list.querySelectorAll('li')).toHaveLength(2)
    expect(screen.getByText('1. Deluxe Double')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Archive Family Suite' })).toBeInTheDocument()
  })

  it('applies per-item classes', () => {
    renderList({ itemClassName: (row) => (row.id === 'r1' ? 'selected' : 'plain') })
    const items = screen.getAllByRole('listitem')
    expect(items[0]).toHaveClass('selected')
    expect(items[1]).toHaveClass('plain')
  })

  it('shows skeletons on the first load', () => {
    renderList({ items: [], status: 'loading' })
    expect(screen.getByLabelText('Rooms')).toHaveAttribute('aria-busy', 'true')
    expect(screen.queryByRole('list')).not.toBeInTheDocument()
  })

  it('uses a custom loading template', () => {
    renderList({ items: [], status: 'loading', renderLoading: () => <p>Loading rooms…</p> })
    expect(screen.getByText('Loading rooms…')).toBeInTheDocument()
  })

  it('shows the error with a retry button when nothing loaded', async () => {
    const onRetry = vi.fn()
    renderList({ items: [], status: 'error', error: 'Rooms could not be loaded.', onRetry })
    expect(screen.getByRole('alert')).toHaveTextContent('Rooms could not be loaded.')
    await userEvent.click(screen.getByRole('button', { name: 'Try again' }))
    expect(onRetry).toHaveBeenCalled()
  })

  it('keeps the items and shows a notice when a reload fails', () => {
    renderList({ status: 'error', error: 'Could not refresh.' })
    expect(screen.getByRole('alert')).toHaveTextContent('Could not refresh.')
    expect(screen.getAllByRole('listitem')).toHaveLength(2)
  })

  it('shows the empty state', () => {
    renderList({ items: [], empty: <p>No rooms yet.</p> })
    expect(screen.getByText('No rooms yet.')).toBeInTheDocument()
  })

  it('loads more from the button and shows the end text when done', async () => {
    const onLoadMore = vi.fn()
    const { rerender } = renderList({ pagination: { hasMore: true, loadingMore: false, onLoadMore, label: 'Show more rooms' } })
    await userEvent.click(screen.getByRole('button', { name: 'Show more rooms' }))
    expect(onLoadMore).toHaveBeenCalled()

    rerender(
      <HeadlessList<Row>
        items={rows}
        getKey={(row) => row.id}
        status="success"
        renderItem={(row) => row.name}
        pagination={{ hasMore: false, loadingMore: false, onLoadMore, endText: 'That is every room.' }}
      />,
    )
    expect(screen.getByText('That is every room.')).toBeInTheDocument()
    expect(screen.queryByRole('button')).not.toBeInTheDocument()
  })

  it('shows a load-more error and keeps the button for a retry', () => {
    renderList({ pagination: { hasMore: true, loadingMore: false, onLoadMore: () => {}, error: 'The next rooms did not load.' } })
    expect(screen.getByRole('alert')).toHaveTextContent('The next rooms did not load.')
    expect(screen.getByRole('button', { name: 'Load more' })).toBeEnabled()
  })

  it('marks the list busy while loading more', () => {
    renderList({ pagination: { hasMore: true, loadingMore: true, onLoadMore: () => {} } })
    expect(screen.getByRole('list')).toHaveAttribute('aria-busy', 'true')
    expect(screen.getByRole('button', { name: 'Loading…' })).toHaveAttribute('aria-busy', 'true')
  })

  it('renders as a div list when asked', () => {
    const { container } = renderList({ as: 'div' })
    expect(container.querySelector('li')).toBeNull()
  })
})

describe('useLoadMoreSentinel', () => {
  let callback: IntersectionObserverCallback = () => {}
  const observe = vi.fn()
  const disconnect = vi.fn()

  beforeEach(() => {
    observe.mockClear()
    disconnect.mockClear()
    vi.stubGlobal(
      'IntersectionObserver',
      class {
        constructor(cb: IntersectionObserverCallback) {
          callback = cb
        }
        observe = observe
        disconnect = disconnect
      },
    )
  })

  afterEach(() => vi.unstubAllGlobals())

  it('calls onLoadMore when the sentinel becomes visible', () => {
    const onLoadMore = vi.fn()
    const { result } = renderHook(() => useLoadMoreSentinel({ enabled: true, onLoadMore }))
    const node = document.createElement('span')
    act(() => result.current(node))
    expect(observe).toHaveBeenCalledWith(node)

    callback([{ isIntersecting: false } as IntersectionObserverEntry], {} as IntersectionObserver)
    expect(onLoadMore).not.toHaveBeenCalled()
    callback([{ isIntersecting: true } as IntersectionObserverEntry], {} as IntersectionObserver)
    expect(onLoadMore).toHaveBeenCalledTimes(1)
  })

  it('does not observe while disabled', () => {
    const { result } = renderHook(() => useLoadMoreSentinel({ enabled: false, onLoadMore: () => {} }))
    act(() => result.current(document.createElement('span')))
    expect(observe).not.toHaveBeenCalled()
  })

  it('disconnects when the node goes away', () => {
    const { result } = renderHook(() => useLoadMoreSentinel({ enabled: true, onLoadMore: () => {} }))
    act(() => result.current(document.createElement('span')))
    act(() => result.current(null))
    expect(disconnect).toHaveBeenCalled()
  })
})
