import { db } from '@/mocks'
import { FormRejection } from '@/shared/errors'
import { authorizeMockApi, setupMockApi } from '@/test/mockApi'

import { PackageConflict } from '../errors'
import { discountService } from './discountService'

setupMockApi()
beforeEach(authorizeMockApi)

describe('discountService', () => {
  it('lists packages with how many rooms use each (PP-DISCOUNT-S01)', async () => {
    const packages = await discountService.listPackages()
    expect(packages.map(({ name, value, active, roomCount }) => ({ name, value, active, roomCount }))).toEqual([
      { name: 'Winter Saver', value: 10, active: true, roomCount: 2 },
      { name: 'Long Stay', value: 15, active: true, roomCount: 1 },
      { name: 'Weekend Escape', value: 7, active: true, roomCount: 0 },
      { name: 'Early Bird', value: 8, active: false, roomCount: 0 },
    ])
    expect(packages[0]).toMatchObject({ id: 'p-winter', kind: 'percent', version: 1 })
  })

  it('creates a percent package, and explains a name already in use or a bad percent', async () => {
    expect(await discountService.createPackage({ name: ' Tet Holiday ', percent: 12 })).toMatchObject({ name: 'Tet Holiday', value: 12, kind: 'percent', active: true, roomCount: 0 })
    const taken = await discountService.createPackage({ name: 'winter saver', percent: 5 }).catch((error: unknown) => error)
    expect(taken).toBeInstanceOf(FormRejection)
    expect((taken as FormRejection).fields).toEqual({ name: 'A package with this name already exists.' })
    const bad = await discountService.createPackage({ name: 'Too much', percent: 120 }).catch((error: unknown) => error)
    expect((bad as FormRejection).fields).toEqual({ percent: 'A whole percent from 1 to 100.' })
  })

  it('edits with the version it read, and reports someone else’s change', async () => {
    expect(await discountService.updatePackage('p-weekend', { name: 'Weekend Break', percent: 9 }, 1)).toMatchObject({ name: 'Weekend Break', value: 9, version: 2 })
    const conflict = await discountService.updatePackage('p-weekend', { name: 'Weekend', percent: 9 }, 1).catch((error: unknown) => error)
    expect(conflict).toBeInstanceOf(PackageConflict)
    expect((conflict as PackageConflict).current).toMatchObject({ name: 'Weekend Break', version: 2 })
  })

  it('cancels a package: its rooms go back to full price', async () => {
    expect(await discountService.cancelPackage('p-winter')).toMatchObject({ active: false, roomCount: 0 })
    expect(db.rooms.filter((room) => room.packageId === 'p-winter')).toHaveLength(0)
    expect(await discountService.cancelPackage('p-winter')).toMatchObject({ active: false })
  })

  it('lists rooms with their price and package, and puts one package on a room', async () => {
    const rooms = await discountService.listRoomPolicies()
    expect(rooms.find((room) => room.roomId === 'r-family')).toEqual({ roomId: 'r-family', roomName: 'Family Suite', branchName: 'Sunrise Da Lat', price: { amount: 23000, currency: 'USD' }, packageId: 'p-longstay' })
    expect(await discountService.assignPackage('r-family', 'p-winter')).toMatchObject({ packageId: 'p-winter' })
    expect(await discountService.assignPackage('r-family', null)).toMatchObject({ packageId: null })
  })

  it('refuses a cancelled package for a room', async () => {
    const failure = await discountService.assignPackage('r-twin', 'p-early').catch((error: unknown) => error)
    expect(failure).toBeInstanceOf(FormRejection)
    expect((failure as FormRejection).fields).toEqual({ package: 'That package was cancelled. Choose another.' })
  })
})
