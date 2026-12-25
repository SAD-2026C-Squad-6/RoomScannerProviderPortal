/** Catalogue calls for branches and reference data. The only rooms code that knows URLs and DTOs. */
import { endpoints } from '@/config/endpoints'
import type { CreateBranchRequest, ListingBranch, ListingBranchPage, ListingReferenceData } from '@/shared/contract'
import { toFormRejection, type RejectionRules } from '@/shared/errors'
import { http } from '@/shared/http'

import type { Branch, CatalogueReference, NewBranch } from '../types'
import { toBranch, toCatalogueReference } from './mappers'

/** Providers run a handful of branches; read them all, a page at a time, up to a safe cap. */
/** The contract allows 1–50 per page. */
const BRANCH_PAGE_SIZE = 50
const MAX_BRANCH_PAGES = 20

const branchRejections: RejectionRules = { fieldNames: { cityId: 'city' } }

export const catalogueService = {
  async getReference(signal?: AbortSignal): Promise<CatalogueReference> {
    return toCatalogueReference(await http.get<ListingReferenceData>(endpoints.catalogue.referenceData, { signal }))
  },

  /** Every branch the provider owns, oldest first. */
  async listBranches(signal?: AbortSignal): Promise<Branch[]> {
    const branches: Branch[] = []
    let cursor: string | null = null
    for (let page = 0; page < MAX_BRANCH_PAGES; page += 1) {
      const query: Record<string, string | number> = { limit: BRANCH_PAGE_SIZE }
      if (cursor) query.cursor = cursor
      const reply: ListingBranchPage = await http.get<ListingBranchPage>(endpoints.catalogue.branches, { query, signal })
      branches.push(...reply.items.map(toBranch))
      cursor = reply.nextCursor
      if (!cursor) break
    }
    return branches
  },

  /** PP-ROOM-S01. Rejects with a FormRejection naming the form's fields (name, city, address). */
  async createBranch(branch: NewBranch): Promise<Branch> {
    const body: CreateBranchRequest = { name: branch.name, address: branch.address, cityId: branch.cityId }
    try {
      return toBranch(await http.post<ListingBranch>(endpoints.catalogue.branches, body))
    } catch (error) {
      throw toFormRejection(error, branchRejections)
    }
  },
}
