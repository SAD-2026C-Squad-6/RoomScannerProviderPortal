import { http, HttpResponse } from 'msw'

import { endpoints } from '@/config/endpoints'
import type { PatchProfileRequest, PmsCheckoutRequest, PmsCheckoutResponse, ProviderCategory } from '@/shared/contract'

import { db } from '../db'
import { apiError, latency, mockTiming, readJson, requireAuth, serviceDown } from '../respond'

const categories: ProviderCategory[] = ['Resort', 'Hotel', 'Motel/Hostel', 'Homestay']

export const accountHandlers = [
  http.get(endpoints.account.me, async ({ request }) => {
    await latency()
    return requireAuth(request) ?? serviceDown('account') ?? HttpResponse.json(db.profile)
  }),

  http.patch(endpoints.account.me, async ({ request }) => {
    await latency()
    const blocked = requireAuth(request) ?? serviceDown('account')
    if (blocked) return blocked
    const body = await readJson<PatchProfileRequest>(request)
    if (!body || typeof body.version !== 'number') return apiError(400, 'INVALID_REQUEST', 'Send the version you last read.', [{ field: 'version', issue: 'Required.' }])
    if (body.version !== db.profile.version) return apiError(409, 'VERSION_CONFLICT', 'The profile changed since you opened it.')
    const details = [
      ...(['companyName', 'phone', 'address', 'countryOfResidence'] as const)
        .filter((field) => field in body && !String(body[field] ?? '').trim())
        .map((field) => ({ field, issue: 'Required.' })),
      ...(body.providerCategory && !categories.includes(body.providerCategory) ? [{ field: 'providerCategory', issue: 'Not a provider category.' }] : []),
    ]
    if (details.length) return apiError(400, 'INVALID_REQUEST', 'Some details are not valid.', details)
    const { version: _version, ...changes } = body
    db.profile = { ...db.profile, ...changes, version: db.profile.version + 1 }
    return HttpResponse.json(db.profile)
  }),

  http.put(endpoints.account.logo, async ({ request }) => {
    await latency()
    const blocked = requireAuth(request) ?? serviceDown('account')
    if (blocked) return blocked
    const file = (await request.formData()).get('file')
    if (!(file instanceof File)) return apiError(400, 'INVALID_REQUEST', 'Attach an image.', [{ field: 'file', issue: 'Required.' }])
    if (!['image/jpeg', 'image/png'].includes(file.type)) return apiError(415, 'UNSUPPORTED_MEDIA_TYPE', 'Use a JPEG or PNG.')
    if (file.size > 5 * 1024 * 1024) return apiError(413, 'PAYLOAD_TOO_LARGE', 'The image is over 5 MB.')
    const logoUrl = typeof URL.createObjectURL === 'function' ? URL.createObjectURL(file) : `mock://logo/${file.name}`
    db.profile = { ...db.profile, logoUrl, version: db.profile.version + 1 }
    return HttpResponse.json(db.profile)
  }),

  http.get(endpoints.account.pmsSubscription, async ({ request }) => {
    await latency()
    return requireAuth(request) ?? serviceDown('account') ?? HttpResponse.json(db.pms)
  }),

  // Stripe is skipped: the "checkout" returns to the app, and the subscription turns ACTIVE a
  // moment later, as it would after the signed webhook (so the return page polls).
  http.post(endpoints.account.pmsCheckout, async ({ request }) => {
    await latency()
    const blocked = requireAuth(request) ?? serviceDown('account')
    if (blocked) return blocked
    if (db.pms.status === 'ACTIVE') return apiError(409, 'CONFLICT', 'The subscription is already active.')
    const returnUrl = (await readJson<PmsCheckoutRequest>(request))?.returnUrl
    if (!returnUrl) return apiError(400, 'INVALID_REQUEST', 'Send where to come back to.', [{ field: 'returnUrl', issue: 'Required.' }])
    setTimeout(() => {
      const start = new Date()
      const end = new Date(start)
      end.setFullYear(end.getFullYear() + 1)
      db.pms = { ...db.pms, status: 'ACTIVE', periodStart: start.toISOString(), periodEnd: end.toISOString() }
    }, mockTiming.settleMs)
    const back = new URL(returnUrl, 'http://localhost')
    back.searchParams.set('status', 'success')
    // An app path, so the mock stays in the single-page app: Stripe would send a full URL.
    const body: PmsCheckoutResponse = { checkoutUrl: `${back.pathname}${back.search}` }
    return HttpResponse.json(body)
  }),
]
