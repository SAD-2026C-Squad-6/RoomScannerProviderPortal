import { endpoints } from '@/config/endpoints'
import { db } from '@/mocks'
import type { ListingBranchPage } from '@/shared/contract'
import { FormRejection } from '@/shared/errors'
import { authorizeMockApi, http, HttpResponse, mockServer, setupMockApi } from '@/test/mockApi'

import { catalogueService } from './catalogueService'

setupMockApi()
beforeEach(authorizeMockApi)

describe('catalogueService', () => {
  it('reads the reference data in the app’s own words', async () => {
    const reference = await catalogueService.getReference()
    expect(reference.cities[0]).toEqual({ id: 'VN-DL', name: 'Da Lat', country: 'VN', timeZone: 'Asia/Ho_Chi_Minh' })
    expect(reference.roomTypes).toContain('DOUBLE')
    expect(reference.amenities.find((amenity) => amenity.code === 'FREE_WIFI')?.label).toBeTruthy()
  })

  it('lists every branch, oldest first', async () => {
    const branches = await catalogueService.listBranches()
    expect(branches.map((branch) => branch.id)).toEqual(['b-dalat', 'b-nhatrang', 'b-hoian'])
    expect(branches[0]).toMatchObject({ name: 'Sunrise Da Lat', cityName: 'Da Lat', country: 'VN' })
  })

  it('follows the cursor to the last page', async () => {
    const cursors: (string | null)[] = []
    mockServer.use(
      http.get(endpoints.catalogue.branches, ({ request }) => {
        const cursor = new URL(request.url).searchParams.get('cursor')
        cursors.push(cursor)
        const [first, second, third] = db.branches
        const page: ListingBranchPage = cursor ? { items: [third!], nextCursor: null } : { items: [first!, second!], nextCursor: 'next' }
        return HttpResponse.json(page)
      }),
    )
    expect(await catalogueService.listBranches()).toHaveLength(3)
    expect(cursors).toEqual([null, 'next'])
  })

  it('adds a branch (PP-ROOM-S01)', async () => {
    const branch = await catalogueService.createBranch({ name: 'Sunrise Da Nang', address: '1 Bach Dang', cityId: 'VN-DN' }, 'key-1')
    expect(branch).toMatchObject({ name: 'Sunrise Da Nang', cityId: 'VN-DN', cityName: 'Da Nang' })
    expect(db.branches).toHaveLength(4)
  })

  it('names the form’s fields when a branch is refused', async () => {
    const missing = await catalogueService.createBranch({ name: '', address: '', cityId: 'nowhere' }, 'key-1').catch((error: unknown) => error)
    expect(missing).toBeInstanceOf(FormRejection)
    expect((missing as FormRejection).fields).toEqual({
      name: 'Give the branch a name guests will see.',
      address: 'Enter the street address guests arrive at.',
      city: 'Choose a city.',
    })
    const taken = await catalogueService.createBranch({ name: 'sunrise da lat', address: '2 Le Loi', cityId: 'VN-DL' }, 'key-2').catch((error: unknown) => error)
    expect((taken as FormRejection).fields).toEqual({ name: 'You already have a branch with this name.' })
  })
})
