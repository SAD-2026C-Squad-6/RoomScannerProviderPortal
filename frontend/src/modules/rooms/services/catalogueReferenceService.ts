import { endpoints, paging } from '@/config/endpoints'
import { amenityLabels, humanizeCode } from '@/config/reference'
import { http, type CursorPage } from '@/shared/http'

import type { AmenityOptionDto, Branch, ListingBranchDto, ListingReferenceDataDto, RoomReferenceData } from './types'

/** Stops a misbehaving cursor from looping forever; 20 pages of 50 is far more than a provider has. */
const MAX_BRANCH_PAGES = 20

/** GET /catalogue/branches, following the cursor until the last page. */
export async function listBranches(signal?: AbortSignal): Promise<Branch[]> {
  const branches: Branch[] = []
  let cursor: string | null = null
  for (let page = 0; page < MAX_BRANCH_PAGES; page += 1) {
    const result: CursorPage<ListingBranchDto> = await http.get<CursorPage<ListingBranchDto>>(endpoints.catalogue.branches, {
      query: { cursor, limit: paging.maxLimit },
      signal,
    })
    for (const dto of result.items ?? []) {
      branches.push({ id: dto.branchId, name: dto.name, cityName: dto.cityName, countryCode: dto.countryCode })
    }
    cursor = result.nextCursor ?? null
    if (cursor === null) break
  }
  return branches
}

function toAmenityOption(dto: AmenityOptionDto) {
  const code = typeof dto === 'string' ? dto : dto.code
  const serverLabel = typeof dto === 'string' ? null : dto.label
  return { code, label: serverLabel || amenityLabels[code] || humanizeCode(code) }
}

/** GET /catalogue/reference-data: the fixed amenity and room-type codes the room forms offer. */
export async function getRoomReferenceData(signal?: AbortSignal): Promise<RoomReferenceData> {
  const dto = await http.get<ListingReferenceDataDto>(endpoints.catalogue.referenceData, { signal })
  return {
    amenities: (dto.amenities ?? []).map(toAmenityOption),
    roomTypes: [...(dto.roomTypes ?? [])],
  }
}
