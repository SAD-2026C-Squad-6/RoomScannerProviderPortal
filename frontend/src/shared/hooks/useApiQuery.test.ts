import { act, renderHook, waitFor } from '@testing-library/react'

import { deferred } from '@/test/fixtures/rooms'

import { useApiQuery } from './useApiQuery'

describe('useApiQuery', () => {
  it('loads data for a key', async () => {
    const fetcher = vi.fn().mockResolvedValue('room A')
    const { result } = renderHook(() => useApiQuery('a', fetcher))

    expect(result.current.status).toBe('loading')
    await waitFor(() => expect(result.current.status).toBe('success'))
    expect(result.current.data).toBe('room A')
    expect(result.current.isFetching).toBe(false)
    expect(fetcher).toHaveBeenCalledWith(expect.any(AbortSignal))
  })

  it('reports the thrown error', async () => {
    const failure = new Error('boom')
    const { result } = renderHook(() => useApiQuery('a', () => Promise.reject(failure)))

    await waitFor(() => expect(result.current.status).toBe('error'))
    expect(result.current.error).toBe(failure)
    expect(result.current.data).toBeUndefined()
  })

  it('stays idle and sends nothing for a null key', () => {
    const fetcher = vi.fn()
    const { result } = renderHook(() => useApiQuery(null, fetcher))
    expect(result.current.status).toBe('idle')
    expect(fetcher).not.toHaveBeenCalled()
  })

  it('aborts the old request and ignores its late answer when the key changes', async () => {
    const first = deferred<string>()
    const signals: AbortSignal[] = []
    const fetcher = vi.fn((signal: AbortSignal) => {
      signals.push(signal)
      return signals.length === 1 ? first.promise : Promise.resolve('room B')
    })
    const { result, rerender } = renderHook(({ key }) => useApiQuery(key, fetcher), { initialProps: { key: 'a' } })

    rerender({ key: 'b' })
    await waitFor(() => expect(result.current.data).toBe('room B'))
    expect(signals[0]?.aborted).toBe(true)

    await act(async () => first.resolve('room A'))
    expect(result.current.data).toBe('room B')
  })

  it('reloads on demand, showing loading again after a failure', async () => {
    const fetcher = vi.fn().mockRejectedValueOnce(new Error('down')).mockResolvedValueOnce('back')
    const { result } = renderHook(() => useApiQuery('a', fetcher))
    await waitFor(() => expect(result.current.status).toBe('error'))

    act(() => result.current.reload())
    expect(result.current.status).toBe('loading')
    expect(result.current.error).toBeNull()
    await waitFor(() => expect(result.current.data).toBe('back'))
    expect(fetcher).toHaveBeenCalledTimes(2)
  })

  it('keeps the old data while a reload is in flight', async () => {
    const second = deferred<string>()
    const fetcher = vi.fn().mockResolvedValueOnce('v1').mockReturnValueOnce(second.promise)
    const { result } = renderHook(() => useApiQuery('a', fetcher))
    await waitFor(() => expect(result.current.data).toBe('v1'))

    act(() => result.current.reload())
    expect(result.current.isFetching).toBe(true)
    expect(result.current.data).toBe('v1')
    await act(async () => second.resolve('v2'))
    expect(result.current.data).toBe('v2')
  })

  it('replaces data locally with setData (value or updater)', async () => {
    const { result } = renderHook(() => useApiQuery('a', () => Promise.resolve(1)))
    await waitFor(() => expect(result.current.data).toBe(1))

    act(() => result.current.setData(5))
    expect(result.current.data).toBe(5)
    act(() => result.current.setData((n) => (n ?? 0) + 1))
    expect(result.current.data).toBe(6)
  })

  it('aborts the request on unmount', () => {
    let signal: AbortSignal | undefined
    const { unmount } = renderHook(() =>
      useApiQuery('a', (s) => {
        signal = s
        return new Promise(() => {})
      }),
    )
    unmount()
    expect(signal?.aborted).toBe(true)
  })
})
