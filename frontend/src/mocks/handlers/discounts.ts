import { http, HttpResponse } from 'msw'

import { endpoints } from '@/config/endpoints'
import type { AssignRoomDiscountRequest, CreateDiscountPackageRequest, DiscountPackageDto, DiscountPackagePageDto, PatchDiscountPackageRequest, RoomPolicyDto, RoomPolicyPageDto } from '@/shared/contract'

import { db, newId } from '../db'
import type { MockRoom } from '../data/seed'
import { apiError, invalidPaging, latency, notFound, nowIso, paginate, readJson, requireAuth, route, serviceDown } from '../respond'

const guard = (request: Request) => requireAuth(request) ?? serviceDown('discounts')

/** Package with its live room count. */
function withCount(pkg: DiscountPackageDto): DiscountPackageDto {
  return { ...pkg, roomCount: pkg.status === 'ACTIVE' ? db.rooms.filter((room) => room.packageId === pkg.packageId).length : 0 }
}

function policyOf(room: MockRoom): RoomPolicyDto {
  const branch = db.branches.find((entry) => entry.branchId === room.branchId)
  return { roomId: room.roomId, roomName: room.name, branchName: branch?.name ?? '', pricePerNight: room.sellable!.pricePerNight, packageId: room.packageId }
}

type PackageInput = Partial<CreateDiscountPackageRequest & PatchDiscountPackageRequest>

/** Field problems in the contract's envelope; a name an active package already has is NAME_TAKEN. */
function check(body: PackageInput | null, current?: DiscountPackageDto) {
  const issues: { field: string; issue: string }[] = []
  const name = body?.name?.trim()
  if (body?.name !== undefined || !current) {
    if (!name) issues.push({ field: 'name', issue: 'Give the package a name.' })
    else if (name.length > 60) issues.push({ field: 'name', issue: 'Use 60 characters or fewer.' })
    else if (db.discounts.some((pkg) => pkg.status === 'ACTIVE' && pkg.packageId !== current?.packageId && pkg.name.toLowerCase() === name.toLowerCase()))
      return apiError(409, 'NAME_TAKEN', 'A package with this name already exists.', [{ field: 'name', issue: 'A package with this name already exists.' }])
  }
  if (!current && body?.type !== 'PERCENT' && body?.type !== 'FIXED') issues.push({ field: 'type', issue: 'PERCENT or FIXED.' })
  const type = current?.type ?? body?.type
  if (body?.value !== undefined || !current) {
    const value = body?.value
    if (!Number.isInteger(value) || value! < 1 || (type === 'PERCENT' && value! > 100)) issues.push({ field: 'value', issue: type === 'PERCENT' ? 'A whole percent from 1 to 100.' : 'More than 0.' })
  }
  return issues.length ? apiError(400, 'INVALID_REQUEST', 'Check the package.', issues) : null
}

export const discountHandlers = [
  http.get(endpoints.discounts.roomPolicies, async ({ request }) => {
    await latency()
    const blocked = guard(request)
    if (blocked) return blocked
    const rooms = db.rooms.filter((room) => room.status === 'ACTIVE' && room.sellable)
    const page = paginate(rooms, new URL(request.url))
    if (!page) return invalidPaging()
    const body: RoomPolicyPageDto = { items: page.items.map(policyOf), nextCursor: page.nextCursor }
    return HttpResponse.json(body)
  }),

  http.get(endpoints.discounts.packages, async ({ request }) => {
    await latency()
    const blocked = guard(request)
    if (blocked) return blocked
    const url = new URL(request.url)
    const status = url.searchParams.get('status')
    const page = paginate(
      db.discounts.filter((pkg) => !status || pkg.status === status),
      url,
    )
    if (!page) return invalidPaging()
    const body: DiscountPackagePageDto = { items: page.items.map(withCount), nextCursor: page.nextCursor }
    return HttpResponse.json(body)
  }),

  http.post(endpoints.discounts.packages, async ({ request }) => {
    await latency()
    const blocked = guard(request)
    if (blocked) return blocked
    const body = await readJson<CreateDiscountPackageRequest>(request)
    const problem = check(body)
    if (problem) return problem
    const pkg: DiscountPackageDto = {
      packageId: newId('p'),
      name: body!.name!.trim(),
      type: body!.type!,
      value: body!.value!,
      currency: body!.type === 'FIXED' ? (body!.currency ?? 'USD') : null,
      status: 'ACTIVE',
      eligibility: 'PREMIUM',
      roomCount: 0,
      version: 1,
      createdAt: nowIso(),
      cancelledAt: null,
    }
    db.discounts.unshift(pkg)
    return HttpResponse.json(pkg, { status: 201 })
  }),

  http.patch(route(endpoints.discounts.package, 'packageId'), async ({ request, params }) => {
    await latency()
    const blocked = guard(request)
    if (blocked) return blocked
    const pkg = db.discounts.find((entry) => entry.packageId === params.packageId)
    if (!pkg) return notFound()
    const body = await readJson<PatchDiscountPackageRequest>(request)
    if (body?.version !== pkg.version) return HttpResponse.json({ code: 'VERSION_CONFLICT', message: 'Someone changed this package.', current: withCount(pkg) }, { status: 409 })
    if (pkg.status !== 'ACTIVE') return apiError(409, 'PACKAGE_CANCELLED', 'This package is cancelled.')
    const problem = check(body, pkg)
    if (problem) return problem
    Object.assign(pkg, { ...(body!.name !== undefined && { name: body!.name.trim() }), ...(body!.value !== undefined && { value: body!.value }), version: pkg.version + 1 })
    return HttpResponse.json(withCount(pkg))
  }),

  // Cancelling ends the programme: its rooms go back to full price for new quotes.
  http.post(route(endpoints.discounts.cancel, 'packageId'), async ({ request, params }) => {
    await latency()
    const blocked = guard(request)
    if (blocked) return blocked
    const pkg = db.discounts.find((entry) => entry.packageId === params.packageId)
    if (!pkg) return notFound()
    if (pkg.status === 'ACTIVE') {
      Object.assign(pkg, { status: 'CANCELLED', cancelledAt: nowIso(), version: pkg.version + 1 })
      db.rooms.forEach((room) => {
        if (room.packageId === pkg.packageId) room.packageId = null
      })
    }
    return HttpResponse.json(withCount(pkg))
  }),

  http.put(route(endpoints.discounts.roomPolicy, 'roomId'), async ({ request, params }) => {
    await latency()
    const blocked = guard(request)
    if (blocked) return blocked
    const room = db.rooms.find((entry) => entry.roomId === params.roomId)
    if (!room || !room.sellable) return notFound()
    const body = await readJson<AssignRoomDiscountRequest>(request)
    const packageId = body?.packageId ?? null
    if (packageId && !db.discounts.some((pkg) => pkg.packageId === packageId && pkg.status === 'ACTIVE'))
      return apiError(409, 'PACKAGE_CANCELLED', 'This package is cancelled.', [{ field: 'packageId', issue: 'Choose an active package.' }])
    room.packageId = packageId
    return HttpResponse.json(policyOf(room))
  }),
]
