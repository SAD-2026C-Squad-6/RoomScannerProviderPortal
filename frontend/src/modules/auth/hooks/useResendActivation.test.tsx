import { act, renderHook } from '@testing-library/react'

import { endpoints } from '@/config/endpoints'
import { http, HttpResponse, mockServer, setupMockApi } from '@/test/mockApi'

import { useResendActivation } from './useResendActivation'
import { useSendNewLink } from './useSendNewLink'

setupMockApi()

describe('useResendActivation (PP-REG-S03)', () => {
  it('sends the link again', async () => {
    const { result } = renderHook(() => useResendActivation('owner@example.com'))
    expect(result.current.state).toBe('idle')
    await act(async () => {
      await result.current.resend()
    })
    expect(result.current.state).toBe('sent')
  })

  it('starts over for another account', async () => {
    const { result, rerender } = renderHook(({ identifier }) => useResendActivation(identifier), { initialProps: { identifier: 'owner@example.com' } })
    await act(async () => {
      await result.current.resend()
    })
    expect(result.current.state).toBe('sent')
    rerender({ identifier: '+84912345678' })
    expect(result.current.state).toBe('idle')
  })

  it('does nothing without an email', async () => {
    const { result } = renderHook(() => useResendActivation(null))
    await act(async () => {
      await result.current.resend()
    })
    expect(result.current.state).toBe('idle')
  })

  it('says when the link could not be sent', async () => {
    mockServer.use(http.post(endpoints.auth.resendActivation, () => HttpResponse.json({ code: 'SERVICE_UNAVAILABLE', message: 'Down' }, { status: 503 })))
    const { result } = renderHook(() => useResendActivation('owner@example.com'))
    await act(async () => {
      await result.current.resend()
    })
    expect(result.current.state).toBe('failed')
  })
})

describe('useSendNewLink', () => {
  it('checks the email, then says where the new link went', async () => {
    const { result } = renderHook(() => useSendNewLink())
    await act(async () => {
      await result.current.form.handleSubmit()
    })
    expect(result.current.form.errors.email).toBeTruthy()
    expect(result.current.sentTo).toBeNull()

    act(() => result.current.form.setValue('email', '  owner@example.com '))
    await act(async () => {
      await result.current.form.handleSubmit()
    })
    expect(result.current.sentTo).toBe('owner@example.com')
  })

  it('shows why the link could not be sent', async () => {
    mockServer.use(http.post(endpoints.auth.resendActivation, () => HttpResponse.json({ code: 'SERVICE_UNAVAILABLE', message: 'Down' }, { status: 503 })))
    const { result } = renderHook(() => useSendNewLink())
    act(() => result.current.form.setValue('email', 'owner@example.com'))
    await act(async () => {
      await result.current.form.handleSubmit()
    })
    expect(result.current.sentTo).toBeNull()
    expect(result.current.form.formError).toBeTruthy()
  })
})
