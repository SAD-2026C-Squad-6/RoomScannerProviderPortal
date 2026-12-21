import { act, renderHook, waitFor } from '@testing-library/react'

import { ApiError, apiErrorFromResponse } from '@/shared/http/ApiError'

import { invalidateQueries, useApiMutation, useApiQuery, useCursorList } from '.'

function deferred<T>() {
  let resolve: (value: T) => void = () => {}
  let reject: (reason: unknown) => void = () => {}
  const promise = new Promise<T>((res, rej) => {
    resolve = res
    reject = rej
  })
  return { promise, resolve, reject }
}

describe('useApiQuery', () => {
  it('loads, then shows data', async () => {
    const { result } = renderHook(() => useApiQuery(['room', 'r1'], async () => ({ name: 'Lake View' })))
    expect(result.current.status).toBe('loading')
    await waitFor(() => expect(result.current.status).toBe('success'))
    expect(result.current.data).toEqual({ name: 'Lake View' })
    expect(result.current.fetching).toBe(false)
  })

  it('turns failures into user errors and retries on refetch', async () => {
    const fetcher = vi.fn().mockRejectedValueOnce(apiErrorFromResponse(404, null)).mockResolvedValueOnce('ok')
    const { result } = renderHook(() => useApiQuery(['room', 'x'], fetcher, { subject: 'room' }))
    await waitFor(() => expect(result.current.status).toBe('error'))
    expect(result.current.error?.title).toBe('This room isn’t in your catalogue')
    act(() => result.current.refetch())
    await waitFor(() => expect(result.current.status).toBe('success'))
    expect(result.current.error).toBeNull()
  })

  it('keeps old data on a failed refresh', async () => {
    const fetcher = vi.fn().mockResolvedValueOnce([1]).mockRejectedValueOnce(apiErrorFromResponse(503, null))
    const { result } = renderHook(() => useApiQuery(['list'], fetcher))
    await waitFor(() => expect(result.current.data).toEqual([1]))
    act(() => result.current.refetch())
    await waitFor(() => expect(result.current.status).toBe('error'))
    expect(result.current.data).toEqual([1])
  })

  it('cancels the previous request and never shows the previous key’s data', async () => {
    const first = deferred<string>()
    const signals: AbortSignal[] = []
    const { result, rerender } = renderHook(({ id }) =>
      useApiQuery(['room', id], (signal) => {
        signals.push(signal)
        return id === 'a' ? first.promise : Promise.resolve('room b')
      }),
      { initialProps: { id: 'a' } },
    )
    rerender({ id: 'b' })
    expect(signals[0]?.aborted).toBe(true)
    first.resolve('room a')
    await waitFor(() => expect(result.current.data).toBe('room b'))
  })

  it('waits while disabled', () => {
    const fetcher = vi.fn()
    const { result } = renderHook(() => useApiQuery(['x'], fetcher, { enabled: false }))
    expect(fetcher).not.toHaveBeenCalled()
    expect(result.current.status).toBe('loading')
  })

  it('refetches when invalidated', async () => {
    const fetcher = vi.fn().mockResolvedValue(1)
    renderHook(() => useApiQuery(['bookings', 'count'], fetcher))
    await waitFor(() => expect(fetcher).toHaveBeenCalledTimes(1))
    act(() => invalidateQueries(['bookings']))
    await waitFor(() => expect(fetcher).toHaveBeenCalledTimes(2))
    act(() => invalidateQueries(['rooms']))
    expect(fetcher).toHaveBeenCalledTimes(2)
  })

  it('lets a page update data in place', async () => {
    const { result } = renderHook(() => useApiQuery(['n'], async () => 1))
    await waitFor(() => expect(result.current.data).toBe(1))
    act(() => result.current.setData((value) => (value ?? 0) + 1))
    expect(result.current.data).toBe(2)
  })
})

describe('useCursorList', () => {
  const pages: Record<string, { items: number[]; nextCursor: string | null }> = {
    first: { items: [1, 2], nextCursor: 'c2' },
    c2: { items: [3], nextCursor: null },
  }

  it('loads the first page, then more', async () => {
    const fetchPage = vi.fn(async (cursor: string | undefined) => pages[cursor ?? 'first']!)
    const { result } = renderHook(() => useCursorList(['rooms', 'b1'], fetchPage))
    await waitFor(() => expect(result.current.status).toBe('success'))
    expect(result.current.items).toEqual([1, 2])
    expect(result.current.hasMore).toBe(true)
    act(() => result.current.loadMore())
    expect(result.current.loadingMore).toBe(true)
    await waitFor(() => expect(result.current.items).toEqual([1, 2, 3]))
    expect(result.current.hasMore).toBe(false)
  })

  it('reports a failed next page without losing rows', async () => {
    const fetchPage = vi.fn(async (cursor: string | undefined) => {
      if (cursor) throw new ApiError({ kind: 'network', code: 'NETWORK_ERROR', message: 'x' })
      return pages.first!
    })
    const { result } = renderHook(() => useCursorList(['rooms'], fetchPage))
    await waitFor(() => expect(result.current.status).toBe('success'))
    act(() => result.current.loadMore())
    await waitFor(() => expect(result.current.loadMoreError?.kind).toBe('offline'))
    expect(result.current.items).toEqual([1, 2])
    expect(result.current.hasMore).toBe(true)
  })

  it('starts again for a new key', async () => {
    const { result, rerender } = renderHook(({ branch }) => useCursorList(['rooms', branch], async () => ({ items: [branch], nextCursor: null })), {
      initialProps: { branch: 'a' },
    })
    await waitFor(() => expect(result.current.items).toEqual(['a']))
    rerender({ branch: 'b' })
    expect(result.current.items).toEqual([])
    expect(result.current.status).toBe('loading')
    await waitFor(() => expect(result.current.items).toEqual(['b']))
  })

  it('shows the first-page error', async () => {
    const { result } = renderHook(() => useCursorList(['x'], () => Promise.reject(apiErrorFromResponse(500, null))))
    await waitFor(() => expect(result.current.status).toBe('error'))
    expect(result.current.error?.kind).toBe('server')
  })
})

describe('useApiMutation', () => {
  it('runs once at a time and reports success', async () => {
    const gate = deferred<string>()
    const action = vi.fn(() => gate.promise)
    const onSuccess = vi.fn()
    const { result } = renderHook(() => useApiMutation(action, { onSuccess }))
    let first: Promise<unknown> = Promise.resolve()
    act(() => {
      first = result.current.mutate()
      void result.current.mutate()
    })
    expect(result.current.pending).toBe(true)
    expect(action).toHaveBeenCalledTimes(1)
    gate.resolve('done')
    await act(async () => {
      await expect(first).resolves.toEqual({ ok: true, data: 'done' })
    })
    expect(result.current.pending).toBe(false)
    expect(onSuccess).toHaveBeenCalledWith('done')
  })

  it('reports failure without throwing from mutate', async () => {
    const { result } = renderHook(() => useApiMutation(() => Promise.reject(apiErrorFromResponse(409, { code: 'STATE_CONFLICT', detail: 'Has stays.' }))))
    let outcome: unknown
    await act(async () => {
      outcome = await result.current.mutate()
    })
    expect(outcome).toMatchObject({ ok: false, error: { kind: 'conflict', message: 'Has stays.' } })
    expect(result.current.error?.kind).toBe('conflict')
    act(() => result.current.reset())
    expect(result.current.error).toBeNull()
  })

  it('rejects from run with the original error', async () => {
    const failure = apiErrorFromResponse(400, null)
    const { result } = renderHook(() => useApiMutation(() => Promise.reject(failure)))
    await act(async () => {
      await expect(result.current.run()).rejects.toBe(failure)
    })
  })

  it('invalidates queries after success', async () => {
    const fetcher = vi.fn().mockResolvedValue(0)
    renderHook(() => useApiQuery(['bookings', 'list'], fetcher))
    await waitFor(() => expect(fetcher).toHaveBeenCalledTimes(1))
    const { result } = renderHook(() => useApiMutation(async () => 'ok', { invalidates: [['bookings']] }))
    await act(async () => {
      await result.current.mutate()
    })
    await waitFor(() => expect(fetcher).toHaveBeenCalledTimes(2))
  })
})
