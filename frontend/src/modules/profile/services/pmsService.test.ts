import { db } from '@/mocks'
import { authorizeMockApi, setupMockApi } from '@/test/mockApi'

import { PmsAlreadyActive } from '../errors'
import { pmsService } from './pmsService'

setupMockApi()
beforeEach(authorizeMockApi)

describe('pmsService', () => {
  it('reads the plan in the app’s own words (PP-PMS-S01)', async () => {
    expect(await pmsService.getPlan()).toEqual({ status: 'none', period: null, price: { amount: 20000, currency: 'USD' } })
    db.pms = { ...db.pms, status: 'EXPIRED', periodStart: '2025-12-01T00:00:00Z', periodEnd: '2026-12-01T00:00:00Z' }
    expect(await pmsService.getPlan()).toMatchObject({ status: 'expired', period: { start: '2025-12-01T00:00:00Z', end: '2026-12-01T00:00:00Z' } })
  })

  it('opens a checkout that comes back to the return page', async () => {
    const url = await pmsService.startCheckout('http://localhost:5173/profile/pms/return')
    expect(url).toBe('/profile/pms/return?status=success')
  })

  it('says so when the plan is already active', async () => {
    db.pms = { ...db.pms, status: 'ACTIVE', periodStart: '2026-12-01T00:00:00Z', periodEnd: '2027-12-01T00:00:00Z' }
    expect(await pmsService.startCheckout('http://localhost/profile/pms/return').catch((error: unknown) => error)).toBeInstanceOf(PmsAlreadyActive)
  })
})
