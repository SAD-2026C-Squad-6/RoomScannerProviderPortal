/** Catalogue endpoints as the contract describes them (contract/catalogue-search.openapi.json). */
import { http, HttpResponse } from 'msw'

import { endpoints } from '@/config/endpoints'
import type {
  AmenityCode,
  ArchivedRoom,
  CreateBranchRequest,
  CreateRoomRequest,
  ListingRoom,
  ListingRoomImages,
  PatchRoomRequest,
  ReorderImagesRequest,
  RoomDetail,
  RoomType,
} from '@/shared/contract'

import { makeImage, referenceData, type MockRoom } from '../data/seed'
import { db, hostCategory, newId } from '../db'
import { apiError, invalidPaging, latency, mockTiming, notFound, nowIso, paginate, readJson, requireAuth, serviceDown } from '../respond'

const ROOM_TYPES: RoomType[] = ['BUNK', 'SINGLE_TWIN', 'DOUBLE']
const AMENITIES: AmenityCode[] = ['FREE_WIFI', 'KITCHEN', 'WASHING_MACHINE', 'PETS_ALLOWED']
const MAX_IMAGES = 10
const MAX_IMAGE_BYTES = 5 * 1024 * 1024

const guard = (request: Request) => requireAuth(request) ?? serviceDown('catalogue')

function toListing({ sellable: _sellable, packageId: _packageId, ...room }: MockRoom): ListingRoom {
  return room
}

/** Booking's discount snapshot follows the package on the room (mock: always up to date). */
function toDetail(room: MockRoom): RoomDetail {
  if (room.status !== 'ACTIVE' || !room.sellable) return { ...toListing(room), sellable: null, sellableStatus: 'UNAVAILABLE' }
  const pkg = room.packageId ? db.discounts.find((entry) => entry.packageId === room.packageId && entry.status === 'ACTIVE') : undefined
  const discount = pkg ? { packageId: pkg.packageId, name: pkg.name, type: pkg.type, value: pkg.value, currency: pkg.currency, effectiveUntil: null } : null
  return { ...toListing(room), sellable: { ...room.sellable, discount } }
}

const findRoom = (roomId: string) => db.rooms.find((room) => room.roomId === roomId)

function imagesOf(room: MockRoom): ListingRoomImages {
  return { roomId: room.roomId, images: room.images, version: room.version }
}

function touch(room: MockRoom) {
  room.version += 1
  room.updatedAt = nowIso()
}

function roomIssues(body: Partial<CreateRoomRequest & PatchRoomRequest>, partial: boolean) {
  const issues: { field: string; issue: string }[] = []
  const has = (field: keyof typeof body) => field in body && body[field] !== undefined
  if ((!partial || has('name')) && !String(body.name ?? '').trim()) issues.push({ field: 'name', issue: 'Give the room a name.' })
  if ((!partial || has('roomType')) && !ROOM_TYPES.includes(body.roomType as RoomType)) issues.push({ field: 'roomType', issue: 'Choose a room type.' })
  if ((!partial || has('capacity')) && !(Number.isInteger(body.capacity) && body.capacity! >= 1 && body.capacity! <= 20))
    issues.push({ field: 'capacity', issue: 'A whole number, 1 to 20.' })
  if (has('amenities') && !(Array.isArray(body.amenities) && body.amenities.every((code) => AMENITIES.includes(code))))
    issues.push({ field: 'amenities', issue: 'Unknown amenity.' })
  return issues
}

export const catalogueHandlers = [
  http.get(endpoints.catalogue.referenceData, async ({ request }) => {
    await latency()
    return guard(request) ?? HttpResponse.json(referenceData)
  }),

  http.get(endpoints.catalogue.branches, async ({ request }) => {
    await latency()
    const page = paginate(db.branches, new URL(request.url))
    return guard(request) ?? (page ? HttpResponse.json(page) : invalidPaging())
  }),

  http.post(endpoints.catalogue.branches, async ({ request }) => {
    await latency()
    const blocked = guard(request)
    if (blocked) return blocked
    const body = (await readJson<CreateBranchRequest>(request)) ?? {}
    const city = referenceData.cities.find((entry) => entry.cityId === body.cityId)
    const name = String(body.name ?? '').trim()
    const issues = [
      ...(name ? [] : [{ field: 'name', issue: 'Give the branch a name guests will see.' }]),
      ...(String(body.address ?? '').trim() ? [] : [{ field: 'address', issue: 'Enter the street address guests arrive at.' }]),
      ...(city ? [] : [{ field: 'cityId', issue: 'Choose a city.' }]),
    ]
    if (issues.length) return apiError(400, 'INVALID_REQUEST', 'Some details are not valid.', issues)
    if (db.branches.some((branch) => branch.name.toLowerCase() === name.toLowerCase()))
      return apiError(422, 'INVALID_REQUEST', 'You already have a branch with this name.', [{ field: 'name', issue: 'You already have a branch with this name.' }])
    const now = nowIso()
    const branch = {
      branchId: newId('b'),
      name,
      address: body.address!.trim(),
      cityId: city!.cityId,
      cityName: city!.name,
      countryCode: city!.countryCode,
      timeZone: city!.timeZone,
      providerCategory: hostCategory(),
      version: 1,
      createdAt: now,
      updatedAt: now,
    }
    db.branches.push(branch)
    return HttpResponse.json(branch, { status: 201 })
  }),

  http.get(`${endpoints.catalogue.branches}/:branchId`, async ({ request, params }) => {
    await latency()
    const branch = db.branches.find((entry) => entry.branchId === params.branchId)
    return guard(request) ?? (branch ? HttpResponse.json(branch) : notFound())
  }),

  http.get(endpoints.catalogue.rooms, async ({ request }) => {
    await latency()
    const blocked = guard(request)
    if (blocked) return blocked
    const url = new URL(request.url)
    const branchId = url.searchParams.get('branchId')
    const status = url.searchParams.get('status')
    const matching = db.rooms.filter((room) => (!branchId || room.branchId === branchId) && (!status || room.status === status)).map(toListing)
    const page = paginate(matching, url)
    return page ? HttpResponse.json(page) : invalidPaging()
  }),

  // A new room is a DRAFT until Booking accepts its price and quantity; a price of 0 is refused.
  http.post(`${endpoints.catalogue.branches}/:branchId/rooms`, async ({ request, params }) => {
    await latency()
    const blocked = guard(request)
    if (blocked) return blocked
    if (!db.branches.some((branch) => branch.branchId === params.branchId)) return notFound()
    const body = (await readJson<CreateRoomRequest>(request)) ?? {}
    const issues = roomIssues(body, false)
    const rate = body.sellable?.nightlyRate
    if (!rate || !Number.isInteger(rate.amount) || rate.amount < 0) issues.push({ field: 'sellable.nightlyRate.amount', issue: 'Enter a price.' })
    if (!Number.isInteger(body.sellable?.baseQuantity) || body.sellable!.baseQuantity < 1)
      issues.push({ field: 'sellable.baseQuantity', issue: 'At least 1 unit.' })
    if (issues.length) return apiError(400, 'INVALID_REQUEST', 'Some details are not valid.', issues)
    const now = nowIso()
    const room: MockRoom = {
      roomId: newId('r'),
      branchId: String(params.branchId),
      name: body.name!.trim(),
      roomType: body.roomType!,
      capacity: body.capacity!,
      amenities: body.amenities ?? [],
      images: [],
      status: 'DRAFT',
      statusReason: null,
      providerCategory: hostCategory(),
      version: 1,
      createdAt: now,
      updatedAt: now,
      packageId: body.sellable!.packageId ?? null,
      sellable: null,
    }
    db.rooms.push(room)
    setTimeout(() => {
      if (rate!.amount === 0) {
        room.statusReason = 'Booking and payment refused the price: it must be above zero.'
      } else {
        room.status = 'ACTIVE'
        room.sellable = { pricePerNight: rate!, baseQuantity: body.sellable!.baseQuantity, discount: null, asOf: nowIso() }
      }
      touch(room)
    }, mockTiming.settleMs)
    return HttpResponse.json(toListing(room), { status: 201 })
  }),

  http.get(`${endpoints.catalogue.rooms}/:roomId`, async ({ request, params }) => {
    await latency()
    const room = findRoom(String(params.roomId))
    return guard(request) ?? (room ? HttpResponse.json(toDetail(room)) : notFound())
  }),

  http.patch(`${endpoints.catalogue.rooms}/:roomId`, async ({ request, params }) => {
    await latency()
    const blocked = guard(request)
    if (blocked) return blocked
    const room = findRoom(String(params.roomId))
    if (!room) return notFound()
    const body = (await readJson<PatchRoomRequest>(request)) ?? {}
    if (typeof body.version !== 'number') return apiError(400, 'INVALID_REQUEST', 'Send the version you last read.', [{ field: 'version', issue: 'Required.' }])
    const fields = (['name', 'roomType', 'capacity', 'amenities'] as const).filter((field) => body[field] !== undefined)
    if (fields.length === 0) return apiError(400, 'INVALID_REQUEST', 'Change at least one detail.')
    if (room.status === 'ARCHIVE_PENDING') return apiError(422, 'INVALID_REQUEST', 'This room is being archived and can no longer change.')
    if (body.version !== room.version) return apiError(409, 'VERSION_CONFLICT', 'Someone saved this room while you were editing.')
    const issues = roomIssues(body, true)
    if (issues.length) return apiError(400, 'INVALID_REQUEST', 'Some details are not valid.', issues)
    Object.assign(room, Object.fromEntries(fields.map((field) => [field, field === 'name' ? body.name!.trim() : body[field]])))
    touch(room)
    return HttpResponse.json(toListing(room))
  }),

  // Archive goes through Booking: ARCHIVE_PENDING (202) first, archived a moment later.
  // Repeating the call returns the current state.
  http.post(`${endpoints.catalogue.rooms}/:roomId/archive`, async ({ request, params }) => {
    await latency()
    const blocked = guard(request)
    if (blocked) return blocked
    const roomId = String(params.roomId)
    const archived = db.archivedRooms.find((entry) => entry.roomId === roomId)
    if (archived) return HttpResponse.json(archived)
    const room = findRoom(roomId)
    if (!room) return notFound()
    if (room.status !== 'ARCHIVE_PENDING') {
      room.status = 'ARCHIVE_PENDING'
      touch(room)
      setTimeout(() => {
        const current = findRoom(roomId)
        if (!current) return
        db.rooms = db.rooms.filter((entry) => entry.roomId !== roomId)
        const record: ArchivedRoom = {
          roomId,
          branchId: current.branchId,
          name: current.name,
          roomType: current.roomType,
          capacity: current.capacity,
          amenities: current.amenities,
          archivedAt: nowIso(),
        }
        db.archivedRooms.unshift(record)
      }, mockTiming.settleMs)
    }
    return HttpResponse.json(toListing(room), { status: 202 })
  }),

  http.get(endpoints.catalogue.archivedRooms, async ({ request }) => {
    await latency()
    const page = paginate(db.archivedRooms, new URL(request.url))
    return guard(request) ?? (page ? HttpResponse.json(page) : invalidPaging())
  }),

  http.get(`${endpoints.catalogue.archivedRooms}/:roomId`, async ({ request, params }) => {
    await latency()
    const room = db.archivedRooms.find((entry) => entry.roomId === params.roomId)
    return guard(request) ?? (room ? HttpResponse.json(room) : notFound())
  }),

  http.post(`${endpoints.catalogue.rooms}/:roomId/images`, async ({ request, params }) => {
    await latency()
    const blocked = guard(request)
    if (blocked) return blocked
    const room = findRoom(String(params.roomId))
    if (!room) return notFound()
    if (room.status !== 'ACTIVE') return apiError(409, 'VERSION_CONFLICT', 'Only rooms on sale can change photos.', [{ field: 'room', issue: 'Images can be changed only on an active room' }])
    const file = (await request.formData()).get('file')
    if (!(file instanceof File)) return apiError(400, 'INVALID_REQUEST', 'Attach an image.', [{ field: 'file', issue: 'Required.' }])
    if (!['image/jpeg', 'image/png'].includes(file.type)) return apiError(415, 'UNSUPPORTED_MEDIA_TYPE', `${file.name} isn’t a JPEG or PNG.`)
    if (file.size > MAX_IMAGE_BYTES) return apiError(413, 'PAYLOAD_TOO_LARGE', `${file.name} is over 5 MB.`)
    if (room.images.length >= MAX_IMAGES) return apiError(409, 'IMAGE_LIMIT_REACHED', `${file.name} wasn’t added. A room can have 10 photos.`)
    const image = makeImage(file.name, room.images.length)
    if (typeof URL.createObjectURL === 'function') {
      const url = URL.createObjectURL(file)
      Object.assign(image, { thumbnailUrl: url, fullUrl: url, contentType: file.type })
    }
    room.images = [...room.images, image]
    touch(room)
    return HttpResponse.json(imagesOf(room), { status: 201 })
  }),

  http.delete(`${endpoints.catalogue.rooms}/:roomId/images/:imageId`, async ({ request, params }) => {
    await latency()
    const blocked = guard(request)
    if (blocked) return blocked
    const room = findRoom(String(params.roomId))
    if (!room || !room.images.some((image) => image.imageId === params.imageId)) return notFound()
    room.images = room.images.filter((image) => image.imageId !== params.imageId).map((image, position) => ({ ...image, position }))
    touch(room)
    return HttpResponse.json(imagesOf(room))
  }),

  http.put(`${endpoints.catalogue.rooms}/:roomId/images/order`, async ({ request, params }) => {
    await latency()
    const blocked = guard(request)
    if (blocked) return blocked
    const room = findRoom(String(params.roomId))
    if (!room) return notFound()
    const body = (await readJson<ReorderImagesRequest>(request)) ?? {}
    if (body.version !== room.version) return apiError(409, 'VERSION_CONFLICT', 'The photos changed since you opened this room.')
    const ids = body.imageIds ?? []
    const current = room.images.map((image) => image.imageId)
    if (ids.length !== current.length || new Set(ids).size !== ids.length || !ids.every((id) => current.includes(id)))
      return apiError(422, 'INVALID_REQUEST', 'List every photo of the room exactly once.', [{ field: 'imageIds', issue: 'List every photo once.' }])
    room.images = ids.map((id, position) => ({ ...room.images.find((image) => image.imageId === id)!, position }))
    touch(room)
    return HttpResponse.json(imagesOf(room))
  }),
]
