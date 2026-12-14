import { act, render, renderHook, screen } from '@testing-library/react'
import type { ReactNode } from 'react'

import { sessionBridge } from './sessionBridge'
import { initialSessionState, sessionReducer } from './sessionReducer'
import { SessionProvider } from './SessionProvider'
import type { SessionState, SessionUser } from './types'
import { useSession, useSessionActions } from './useSession'

const user: SessionUser = {
  id: 'u-1',
  email: 'owner@hotel.vn',
  companyName: 'Sea Breeze',
  role: 'RECEPTIONIST',
  authMethod: 'LOCAL',
  countryOfResidence: 'VN',
  pmsEntitled: false,
}

const signedIn: SessionState = { status: 'authenticated', user, endReason: null }

const wrapper = ({ children }: { children: ReactNode }) => <SessionProvider>{children}</SessionProvider>

afterEach(() => sessionBridge.clearAccessToken())

describe('sessionReducer', () => {
  it('starts, updates and ends a session', () => {
    let state = sessionReducer(initialSessionState, { type: 'session/started', user })
    expect(state).toEqual(signedIn)

    state = sessionReducer(state, { type: 'session/userUpdated', changes: { pmsEntitled: true } })
    expect(state.user?.pmsEntitled).toBe(true)

    state = sessionReducer(state, { type: 'session/ended', reason: 'expired' })
    expect(state).toEqual({ status: 'anonymous', user: null, endReason: 'expired' })
  })

  it('treats a failed restore as anonymous only during start-up', () => {
    expect(sessionReducer(initialSessionState, { type: 'session/restoreFailed' }).status).toBe('anonymous')
    expect(sessionReducer(signedIn, { type: 'session/restoreFailed' })).toBe(signedIn)
  })

  it('does not report "expired" when nobody was signed in', () => {
    expect(sessionReducer(initialSessionState, { type: 'session/ended', reason: 'expired' })).toEqual({
      status: 'anonymous',
      user: null,
      endReason: null,
    })
  })

  it('ignores user updates when signed out', () => {
    const anonymous: SessionState = { status: 'anonymous', user: null, endReason: null }
    expect(sessionReducer(anonymous, { type: 'session/userUpdated', changes: { companyName: 'x' } })).toBe(anonymous)
  })
})

describe('SessionProvider + hooks', () => {
  it('stores the token in the bridge before the state update', () => {
    const { result } = renderHook(() => useSession(), { wrapper })
    expect(result.current.isRestoring).toBe(true)

    act(() => result.current.startSession({ accessToken: 'jwe-1', expiresIn: 900, user }))

    expect(sessionBridge.getAccessToken()).toBe('jwe-1')
    expect(result.current.isAuthenticated).toBe(true)
    expect(result.current.isReceptionist).toBe(true)
  })

  it('clears the token on logout', () => {
    const { result } = renderHook(() => useSession(), { wrapper })
    act(() => result.current.startSession({ accessToken: 'jwe-1', expiresIn: 900, user }))
    act(() => result.current.endSession())

    expect(sessionBridge.getAccessToken()).toBeNull()
    expect(result.current).toMatchObject({ status: 'anonymous', user: null, endReason: 'logout' })
  })

  it('ends the session when the HTTP library reports expiry', () => {
    const { result } = renderHook(() => useSession(), { wrapper })
    act(() => result.current.startSession({ accessToken: 'jwe-1', expiresIn: 900, user }))
    act(() => sessionBridge.notify({ type: 'expired' }))

    expect(result.current).toMatchObject({ status: 'anonymous', endReason: 'expired' })
    expect(sessionBridge.getAccessToken()).toBeNull()
  })

  it('keeps actions stable so action-only consumers do not re-render', () => {
    let renders = 0
    function LogoutButton() {
      renders += 1
      useSessionActions()
      return <span>logout</span>
    }
    function Starter() {
      const { startSession } = useSessionActions()
      return <button onClick={() => startSession({ accessToken: 't', expiresIn: 60, user })}>start</button>
    }
    render(
      <SessionProvider>
        <LogoutButton />
        <Starter />
      </SessionProvider>,
    )
    act(() => screen.getByRole('button', { name: 'start' }).click())
    expect(renders).toBe(1)
  })

  it('settles a failed start-up restore as anonymous without an "expired" message', () => {
    const { result } = renderHook(() => useSession(), { wrapper })
    act(() => result.current.markRestoreFailed())

    expect(result.current).toMatchObject({ status: 'anonymous', user: null, endReason: null })
    expect(result.current.isRestoring).toBe(false)
    expect(result.current.isAuthenticated).toBe(false)
  })

  it('does not sign out a live session when a late restore failure arrives', () => {
    const { result } = renderHook(() => useSession(), { wrapper })
    act(() => result.current.startSession({ accessToken: 'jwe-1', expiresIn: 900, user }))
    act(() => result.current.markRestoreFailed())

    expect(result.current.isAuthenticated).toBe(true)
    expect(sessionBridge.getAccessToken()).toBe('jwe-1')
  })

  it('updates the signed-in user (profile edit, PMS entitlement) without touching the token', () => {
    const { result } = renderHook(() => useSession(), { wrapper })
    act(() => result.current.startSession({ accessToken: 'jwe-1', expiresIn: 900, user }))
    act(() => result.current.updateUser({ pmsEntitled: true, companyName: 'Sea Breeze Resort' }))

    expect(result.current.user).toEqual({ ...user, pmsEntitled: true, companyName: 'Sea Breeze Resort' })
    expect(result.current.isAuthenticated).toBe(true)
    expect(sessionBridge.getAccessToken()).toBe('jwe-1')
  })

  it('ignores a user update while signed out', () => {
    const { result } = renderHook(() => useSession(), { wrapper })
    act(() => result.current.markRestoreFailed())
    act(() => result.current.updateUser({ pmsEntitled: true }))
    expect(result.current.user).toBeNull()
  })

  it('accepts an initial state (signed in) and derives the role flag from it', () => {
    const { result } = renderHook(() => useSession(), {
      wrapper: ({ children }) => <SessionProvider initialState={signedIn}>{children}</SessionProvider>,
    })
    expect(result.current).toMatchObject({ isAuthenticated: true, isRestoring: false, isReceptionist: true })
  })

  it('throws a clear error outside the provider', () => {
    vi.spyOn(console, 'error').mockImplementation(() => {})
    expect(() => renderHook(() => useSession())).toThrow(/inside <SessionProvider>/)
  })
})

describe('sessionBridge', () => {
  it('reports expiry with a safety margin', () => {
    sessionBridge.setAccessToken('t', 60, 0)
    expect(sessionBridge.isAccessTokenExpiring(15_000, 40_000)).toBe(false)
    expect(sessionBridge.isAccessTokenExpiring(15_000, 50_000)).toBe(true)
  })

  it('unsubscribes listeners', () => {
    const listener = vi.fn()
    const unsubscribe = sessionBridge.subscribe(listener)
    unsubscribe()
    sessionBridge.notify({ type: 'tokenRefreshed' })
    expect(listener).not.toHaveBeenCalled()
  })
})
