import { act, renderHook, waitFor } from '@testing-library/react'

import { endpoints } from '@/config/endpoints'
import { db, route } from '@/mocks'
import { authorizeMockApi, http, HttpResponse, mockServer, setupMockApi } from '@/test/mockApi'

import { useBookingWorkflow } from './useBookingWorkflow'

setupMockApi()
beforeEach(authorizeMockApi)

const statusOf = (ref: string) => db.bookings.find((booking) => booking.bookingRef === ref)?.status

describe('useBookingWorkflow', () => {
  it('approves a waiting request and reports it (PP-MONEY-S01)', async () => {
    const { result } = renderHook(() => useBookingWorkflow())
    let done: boolean | undefined
    await act(async () => {
      done = await result.current.approve('BK-10482')
    })
    expect(done).toBe(true)
    expect(result.current.outcome).toMatchObject({ kind: 'approved', booking: { ref: 'BK-10482', status: 'confirmed' } })
    expect(result.current.pending).toEqual({})
    expect(result.current.problem).toBeNull()
    expect(statusOf('BK-10482')).toBe('CONFIRMED')
  })

  it('marks the booking pending while the answer is on its way, and ignores a second click', async () => {
    const { result } = renderHook(() => useBookingWorkflow())
    let first: Promise<boolean> | undefined
    let second: boolean | undefined
    await act(async () => {
      first = result.current.approve('BK-10475')
      second = await result.current.approve('BK-10475')
    })
    expect(second).toBe(false)
    await waitFor(() => expect(result.current.pending).toEqual({ 'BK-10475': 'approve' }))
    await act(async () => {
      await first
    })
    expect(result.current.pending).toEqual({})
    expect(result.current.outcome?.kind).toBe('approved')
  })

  it('calls a cancelled waiting request a decline and a cancelled confirmed stay a cancellation (PP-ROOM-M02)', async () => {
    const { result } = renderHook(() => useBookingWorkflow())
    await act(async () => {
      await result.current.cancel({ ref: 'BK-10479', status: 'waiting' }, '  Fully booked that week.  ')
    })
    expect(result.current.outcome?.kind).toBe('declined')
    expect(db.bookings.find((booking) => booking.bookingRef === 'BK-10479')?.cancelReason).toBe('Fully booked that week.')
    await act(async () => {
      await result.current.cancel({ ref: 'BK-10466', status: 'confirmed' })
    })
    expect(result.current.outcome).toMatchObject({ kind: 'cancelled', booking: { ref: 'BK-10466' } })
  })

  it('archives a finished booking, puts an archived one back, and dismisses the note', async () => {
    const { result } = renderHook(() => useBookingWorkflow())
    await act(async () => {
      await result.current.archive('BK-10458')
    })
    expect(result.current.outcome?.kind).toBe('archived')
    await act(async () => {
      await result.current.unarchive('BK-10402')
    })
    expect(result.current.outcome).toMatchObject({ kind: 'restored', booking: { ref: 'BK-10402' } })
    act(() => result.current.dismiss())
    expect(result.current.outcome).toBeNull()
  })

  it.each([
    ['BK-10468', 'approve', 'This request was already approved.'],
    ['BK-10451', 'approve', 'Tom Becker cancelled this booking before your answer reached us.'],
    ['BK-10462', 'approve', 'This booking was already cancelled.'],
  ] as const)('explains why %s could not be answered when it had moved on', async (ref, action, message) => {
    const { result } = renderHook(() => useBookingWorkflow())
    let done: boolean | undefined
    await act(async () => {
      done = await result.current[action](ref)
    })
    expect(done).toBe(false)
    expect(result.current.problem).toEqual({ ref, action, message })
    expect(result.current.pending).toEqual({})
  })

  it('falls back to a general message when a conflict carries no booking', async () => {
    mockServer.use(http.post(route(endpoints.booking.archive, 'bookingRef'), () => HttpResponse.json({ code: 'BOOKING_STATE_CHANGED', message: 'Changed.' }, { status: 409 })))
    const { result } = renderHook(() => useBookingWorkflow())
    await act(async () => {
      await result.current.archive('BK-10436')
    })
    expect(result.current.problem?.message).toBe('This booking changed before your answer reached us. It now shows its latest state.')
  })

  it('shows the reason field’s message when the reason is refused', async () => {
    const { result } = renderHook(() => useBookingWorkflow())
    await act(async () => {
      await result.current.cancel({ ref: 'BK-10471', status: 'waiting' }, 'x'.repeat(501))
    })
    expect(result.current.problem).toMatchObject({ ref: 'BK-10471', action: 'cancel', message: 'Use 500 characters or fewer.' })
    expect(statusOf('BK-10471')).toBe('PENDING_APPROVAL')
  })

  it('turns other failures into the general message, and clears it on the next try', async () => {
    mockServer.use(http.post(route(endpoints.booking.approve, 'bookingRef'), () => HttpResponse.json({ code: 'INTERNAL', message: 'Boom' }, { status: 500 }), { once: true }))
    const { result } = renderHook(() => useBookingWorkflow())
    await act(async () => {
      await result.current.approve('BK-10471')
    })
    expect(result.current.problem?.message).toMatch(/\S/)
    expect(result.current.problem).toMatchObject({ ref: 'BK-10471', action: 'approve' })
    await act(async () => {
      await result.current.approve('BK-10471')
    })
    expect(result.current.problem).toBeNull()
    expect(result.current.outcome?.kind).toBe('approved')
  })
})
