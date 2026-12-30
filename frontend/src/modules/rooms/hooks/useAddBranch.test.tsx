import { act, renderHook } from '@testing-library/react'

import { endpoints } from '@/config/endpoints'
import { db } from '@/mocks'
import { authorizeMockApi, http, HttpResponse, mockServer, setupMockApi } from '@/test/mockApi'

import { useAddBranch } from './useAddBranch'

setupMockApi()
beforeEach(authorizeMockApi)

const filled = { name: 'Sunrise Da Nang', city: 'VN-DN', address: '1 Bach Dang' }

function setup() {
  const onAdded = vi.fn()
  const hook = renderHook(() => useAddBranch({ branches: [], onAdded }))
  act(() => hook.result.current.setValues(filled))
  const submit = () => act(async () => hook.result.current.handleSubmit())
  return { onAdded, submit, ...hook }
}

/** The first save is lost on the way back; the next ones reach the mock backend. */
function loseFirstReply() {
  const keys: (string | null)[] = []
  mockServer.use(
    http.post(endpoints.catalogue.branches, ({ request }) => {
      keys.push(request.headers.get('Idempotency-Key'))
      return keys.length === 1 ? HttpResponse.error() : undefined
    }),
  )
  return keys
}

describe('useAddBranch (PP-ROOM-S01)', () => {
  it('sends the same key when the form is saved again, and a new one for the next form', async () => {
    const keys = loseFirstReply()
    const first = setup()
    await first.submit()
    expect(first.result.current.formError).toBeTruthy()
    expect(first.onAdded).not.toHaveBeenCalled()
    await first.submit()
    expect(first.onAdded).toHaveBeenCalledWith(expect.objectContaining({ name: 'Sunrise Da Nang' }))
    expect(db.branches).toHaveLength(4)

    await setup().submit()
    expect(keys[0]).toMatch(/^[0-9a-f]{32}$/)
    expect(keys[1]).toBe(keys[0])
    expect(keys[2]).toMatch(/^[0-9a-f]{32}$/)
    expect(keys[2]).not.toBe(keys[0])
  })

  it('says so when an earlier try had already saved the branch with other details', async () => {
    mockServer.use(
      http.post(endpoints.catalogue.branches, () =>
        HttpResponse.json({ code: 'VERSION_CONFLICT', message: 'Reused.', details: [{ field: 'Idempotency-Key', issue: 'Use a new key for every new create' }] }, { status: 409 }),
      ),
    )
    const { result, submit, onAdded } = setup()
    await submit()
    expect(result.current.formError).toBe('This branch was already saved with the details you entered first. Reload the page to see it.')
    expect(onAdded).not.toHaveBeenCalled()
  })
})
